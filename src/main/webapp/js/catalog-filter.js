(function () {
  'use strict';
  var form = document.getElementById('catalog-search');
  var results = document.getElementById('catalog-results');
  var count = document.getElementById('catalog-count');
  var query = document.getElementById('q');
  var shownUrl = new URL(window.location.href);
  var pending;
  var historyTarget;
  var dimTimer;

  function setRail(url) {
    var completed = document.getElementById('rail-tab-completed');
    if (completed.getAttribute('aria-selected') === 'true') {
      url.searchParams.set('rail', 'completed');
    } else if (url.searchParams.has('rail')) {
      url.searchParams.delete('rail');
    }
  }

  function tableAddress(url) {
    var address = new URL(url);
    setRail(address);
    return address.pathname + address.search;
  }

  function finishLoad() {
    pending = null;
    historyTarget = null;
    clearTimeout(dimTimer);
    results.classList.remove('catalog-waiting');
    results.removeAttribute('aria-busy');
  }

  function apply(page, url, fromHistory, typedQuery) {
    var nextResults = page.getElementById(results.id);
    var nextCount = page.getElementById(count.id);
    var title = document.getElementById('catalog-title');
    var nextTitle = page.getElementById(title.id);
    var planning = document.getElementById('catalog-planning');
    var nextPlanning = page.getElementById(planning.id);
    var nextQuery = page.querySelector('#catalog-search #q');
    var fields = Array.from(document.querySelectorAll('[data-catalog-sync]'));
    var nextFields = page.querySelectorAll('[data-catalog-sync]');
    if (!nextResults || !nextResults.firstElementChild || !nextCount || !nextTitle ||
        !nextTitle.hasAttribute('data-term') || !nextPlanning || !nextQuery ||
        nextResults.dataset.signedIn !== results.dataset.signedIn ||
        fields.length !== nextFields.length) {
      throw new Error('Catalog page is incomplete');
    }

    var updates = fields.map(function (field) {
      var replacement = page.getElementById(field.id);
      if (!replacement || replacement.dataset.catalogSync !== field.dataset.catalogSync) {
        throw new Error('Catalog control is missing');
      }
      return {
        field: field,
        attributes: field.dataset.catalogSync.split(' ').map(function (name) {
          var value = replacement.getAttribute(name);
          if (value === null && name !== 'aria-current' && name !== 'disabled') {
            throw new Error('Catalog control is incomplete');
          }
          return { name: name, value: value };
        })
      };
    });

    if (fromHistory) {
      url.hash = window.location.hash;
      if (url.href !== window.location.href) {
        window.history.replaceState(window.history.state, '', url);
      }
    } else if (url.href !== window.location.href) {
      window.history.pushState(null, '', url);
    }
    results.replaceChildren();
    while (nextResults.firstChild) {
      results.appendChild(nextResults.firstChild);
    }
    shownUrl = url;
    planning.replaceWith(nextPlanning);
    if (title.dataset.term !== nextTitle.dataset.term) {
      title.replaceWith(nextTitle);
    }
    count.textContent = nextCount.textContent;
    updates.forEach(function (update) {
      update.attributes.forEach(function (attribute) {
        if (attribute.value === null) {
          update.field.removeAttribute(attribute.name);
        } else {
          update.field.setAttribute(attribute.name, attribute.value);
        }
      });
    });
    if (fromHistory || query.value === typedQuery) {
      query.value = nextQuery.value;
    }
    // Back and Forward change the term too, so the picker shows the term of the page now shown.
    var termSelect = document.getElementById('catalog-term');
    var nextTermSelect = page.getElementById('catalog-term');
    if (termSelect && nextTermSelect && termSelect.value !== nextTermSelect.value) {
      termSelect.value = nextTermSelect.value;
      termSelect.dispatchEvent(new Event('menu-refresh'));
    }
    results.classList.add('catalog-swapping');
    document.dispatchEvent(new Event('catalog-swapped'));
  }

  function load(url, fromHistory, typedQuery) {
    if (pending) {
      pending.abort();
    }
    historyTarget = null;
    if (fromHistory) {
      historyTarget = url;
    }
    setRail(url);
    var request = new AbortController();
    pending = request;
    clearTimeout(dimTimer);
    results.classList.remove('catalog-swapping');
    results.setAttribute('aria-busy', 'true');
    dimTimer = setTimeout(function () {
      results.classList.add('catalog-waiting');
    }, 150);

    fetch(url, { credentials: 'same-origin', cache: 'no-store', signal: request.signal })
      .then(function (response) {
        if (!response.ok || response.redirected) {
          throw new Error('Catalog request failed');
        }
        return response.text();
      }).then(function (html) {
        if (pending !== request) { return; }
        var currentUrl = new URL(url);
        setRail(currentUrl);
        // A rail change also changes the return address in the guest sign-in links.
        if (currentUrl.href !== url.href) {
          load(currentUrl, fromHistory, typedQuery);
          return;
        }
        apply(new DOMParser().parseFromString(html, 'text/html'), url, fromHistory, typedQuery);
        finishLoad();
      }).catch(function () {
        if (pending !== request) { return; }
        setRail(url);
        window.location.assign(url);
      });
  }

  function plainClick(event) {
    return event.button === 0 && !event.ctrlKey && !event.metaKey &&
      !event.shiftKey && !event.altKey && !event.defaultPrevented;
  }

  function loadFromControls(url) {
    var typedQuery = query.value;
    var search = typedQuery.trim();
    if (search) {
      url.searchParams.set('q', search);
    } else if (url.searchParams.has('q')) {
      url.searchParams.delete('q');
    }
    load(url, false, typedQuery);
  }

  form.closest('.filterbar').addEventListener('click', function (event) {
    var link = event.target.closest('a[data-catalog-filter]');
    if (!link || !plainClick(event) || (link.target && link.target !== '_self')) { return; }
    event.preventDefault();
    loadFromControls(new URL(link.href));
  });

  // Picking a term swaps the table like the filter links do; the typed search text comes along.
  var termForm = document.getElementById('catalog-term-form');
  if (termForm) {
    termForm.addEventListener('change', function () {
      var url = new URL(termForm.action);
      url.search = new URLSearchParams(new FormData(termForm));
      loadFromControls(url);
    });
  }

  var modifiedSubmit = false;
  form.addEventListener('click', function (event) {
    if (event.target.closest('button[type="submit"]')) {
      modifiedSubmit = !plainClick(event);
    }
  });
  form.addEventListener('submit', function (event) {
    var useBrowser = modifiedSubmit || (form.target && form.target !== '_self') ||
      (event.submitter && event.submitter.hasAttribute('formtarget'));
    modifiedSubmit = false;
    if (useBrowser || event.defaultPrevented) { return; }
    event.preventDefault();
    var url = new URL(form.action);
    url.search = new URLSearchParams(new FormData(form));
    loadFromControls(url);
  });

  window.addEventListener('popstate', function () {
    var url = new URL(window.location.href);
    var address = tableAddress(url);
    if (address === tableAddress(shownUrl)) {
      if (historyTarget) {
        pending.abort();
        finishLoad();
      }
      return;
    }
    if (!historyTarget || address !== tableAddress(historyTarget)) {
      load(url, true);
    }
  });
}());
