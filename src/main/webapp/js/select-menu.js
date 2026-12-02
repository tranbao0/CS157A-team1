/*
  Dropdown lists in the app's own look, for every <select data-menu>.
  Follows the WAI-ARIA select-only combobox pattern: focus stays on the combobox and
  aria-activedescendant points at the option the arrow keys reached, so screen readers read each choice.
  The select stays in the form, hidden, and keeps its name and value, so forms send the same values as before.
  Picking an option fires input and change on the select, like the browser list does.
  Without JavaScript the plain select stays.
  Another script that sets select.value itself sends a "menu-refresh" event on the select to update the shown text.
  The shown text is also read again on pageshow, since Back and Forward can restore the select without an event.
*/
(function () {
  'use strict';
  var made = 0;

  function enhance(select) {
    if (select.dataset.menuReady) { return; }
    select.dataset.menuReady = 'true';
    made += 1;
    var base = select.id || 'menu-' + made;

    var wrap = document.createElement('div');
    wrap.className = 'menu';
    var combo = document.createElement('div');
    // select's own classes keep field size and chevron, so the closed control looks like before
    combo.className = select.className + ' menu__combo';
    combo.id = base + '-combo';
    combo.tabIndex = 0;
    combo.setAttribute('role', 'combobox');
    combo.setAttribute('aria-haspopup', 'listbox');
    combo.setAttribute('aria-expanded', 'false');
    var value = document.createElement('span');
    value.className = 'menu__value';
    combo.appendChild(value);
    var list = document.createElement('ul');
    list.className = 'menu__list';
    list.id = base + '-list';
    list.tabIndex = -1;
    list.hidden = true;
    list.setAttribute('role', 'listbox');
    combo.setAttribute('aria-controls', list.id);

    // the label names both the combobox and its list; clicking it focuses the combobox like it focused the select
    var label = select.id ? document.querySelector('label[for="' + CSS.escape(select.id) + '"]') : null;
    if (label) {
      if (!label.id) { label.id = base + '-label'; }
      combo.setAttribute('aria-labelledby', label.id);
      list.setAttribute('aria-labelledby', label.id);
      label.addEventListener('click', function (event) {
        event.preventDefault();
        combo.focus();
      });
    } else if (select.hasAttribute('aria-label')) {
      combo.setAttribute('aria-label', select.getAttribute('aria-label'));
      list.setAttribute('aria-label', select.getAttribute('aria-label'));
    }

    var options = Array.from(select.options).map(function (option, index) {
      var item = document.createElement('li');
      item.id = list.id + '-' + index;
      item.className = 'menu__option';
      item.setAttribute('role', 'option');
      item.textContent = option.text;
      if (option.disabled) { item.setAttribute('aria-disabled', 'true'); }
      list.appendChild(item);
      return item;
    });

    // a script that ran first may have focused the select (get-started.js does), the combobox takes that focus over
    var hadFocus = document.activeElement === select;
    select.parentNode.insertBefore(wrap, select);
    wrap.appendChild(combo);
    wrap.appendChild(list);
    wrap.appendChild(select);
    select.hidden = true;
    select.tabIndex = -1;
    if (hadFocus) { combo.focus(); }

    var active = -1;
    var typed = '';
    var typedTimer;
    var closedByEscape = false;

    function isOpen() {
      return combo.getAttribute('aria-expanded') === 'true';
    }

    function showValue() {
      var chosen = select.selectedIndex;
      value.textContent = chosen >= 0 ? select.options[chosen].text : '';
      options.forEach(function (item, index) {
        item.setAttribute('aria-selected', String(index === chosen));
      });
    }

    function usable(index) {
      return index >= 0 && index < options.length && !select.options[index].disabled;
    }

    // next usable option from index in direction step, or index itself at the end of the list
    function next(index, step) {
      for (var i = index + step; i >= 0 && i < options.length; i += step) {
        if (usable(i)) { return i; }
      }
      return index;
    }

    // up to count usable options away, stops at the end of the list
    function jump(index, count, step) {
      var at = index;
      for (var i = 0; i < count && next(at, step) !== at; i += 1) { at = next(at, step); }
      return at;
    }

    function setActive(index) {
      if (!usable(index)) { return; }
      if (options[active]) { options[active].classList.remove('is-active'); }
      active = index;
      var item = options[active];
      item.classList.add('is-active');
      combo.setAttribute('aria-activedescendant', item.id);
      // scrolls only the list, never the page
      if (item.offsetTop < list.scrollTop) {
        list.scrollTop = item.offsetTop;
      } else if (item.offsetTop + item.offsetHeight > list.scrollTop + list.clientHeight) {
        list.scrollTop = item.offsetTop + item.offsetHeight - list.clientHeight;
      }
    }

    // opens upward when there is more room above, so the list never runs off the bottom of the screen
    function place() {
      wrap.classList.remove('is-up');
      var box = combo.getBoundingClientRect();
      var below = window.innerHeight - box.bottom;
      var needed = Math.min(list.scrollHeight, 288) + 12;
      if (below < needed && box.top > below) { wrap.classList.add('is-up'); }
    }

    function open(index) {
      // the select is the source of truth, so the list always opens on what the form will send
      showValue();
      if (!isOpen()) {
        list.hidden = false;
        combo.setAttribute('aria-expanded', 'true');
        wrap.classList.add('is-open');
        place();
      }
      var start = select.selectedIndex >= 0 ? select.selectedIndex : next(-1, 1);
      setActive(index === undefined ? start : index);
    }

    function close() {
      if (!isOpen()) { return; }
      list.hidden = true;
      combo.setAttribute('aria-expanded', 'false');
      combo.removeAttribute('aria-activedescendant');
      wrap.classList.remove('is-open', 'is-up');
      if (options[active]) { options[active].classList.remove('is-active'); }
      active = -1;
    }

    function choose(index) {
      if (!usable(index) || index === select.selectedIndex) { return; }
      select.selectedIndex = index;
      showValue();
      select.dispatchEvent(new Event('input', { bubbles: true }));
      select.dispatchEvent(new Event('change', { bubbles: true }));
    }

    // typing letters jumps to the next option that starts with them, like the browser list
    function typeAhead(letter) {
      clearTimeout(typedTimer);
      typedTimer = setTimeout(function () { typed = ''; }, 600);
      typed += letter.toLowerCase();
      var from = isOpen() ? active : select.selectedIndex;
      // repeating one letter steps through the options that start with it
      var search = typed.split('').every(function (c) { return c === typed[0]; }) ? typed[0] : typed;
      var start = search.length === 1 ? from + 1 : Math.max(from, 0);
      for (var i = 0; i < options.length; i += 1) {
        var index = (start + i) % options.length;
        if (usable(index) && select.options[index].text.toLowerCase().indexOf(search) === 0) {
          if (isOpen()) { setActive(index); } else { open(index); }
          return;
        }
      }
    }

    combo.addEventListener('keydown', function (event) {
      var key = event.key;
      if (!isOpen()) {
        if (key === 'ArrowDown' || key === 'ArrowUp' || key === 'Enter' || key === ' ') {
          event.preventDefault();
          open();
        } else if (key === 'Home') {
          event.preventDefault();
          open(next(-1, 1));
        } else if (key === 'End') {
          event.preventDefault();
          open(next(options.length, -1));
        } else if (key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey) {
          typeAhead(key);
        }
        return;
      }

      if (key === 'ArrowDown') {
        event.preventDefault();
        setActive(next(active, 1));
      } else if (key === 'ArrowUp' && event.altKey) {
        event.preventDefault();
        choose(active);
        close();
      } else if (key === 'ArrowUp') {
        event.preventDefault();
        setActive(next(active, -1));
      } else if (key === 'Home') {
        event.preventDefault();
        setActive(next(-1, 1));
      } else if (key === 'End') {
        event.preventDefault();
        setActive(next(options.length, -1));
      } else if (key === 'PageDown') {
        event.preventDefault();
        setActive(jump(active, 10, 1));
      } else if (key === 'PageUp') {
        event.preventDefault();
        setActive(jump(active, 10, -1));
      } else if (key === 'Enter' || (key === ' ' && !typed)) {
        event.preventDefault();
        choose(active);
        close();
      } else if (key === 'Escape') {
        // closes only the list, so Esc in the sign-up dialog does not also close the dialog
        event.preventDefault();
        event.stopPropagation();
        closedByEscape = true;
        close();
      } else if (key === 'Tab') {
        choose(active);
        close();
      } else if (key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey) {
        event.preventDefault();
        typeAhead(key);
      }
    });

    var dialog = wrap.closest('dialog');
    if (dialog) {
      dialog.addEventListener('cancel', function (event) {
        if (closedByEscape) { event.preventDefault(); }
        closedByEscape = false;
      });
    }
    combo.addEventListener('keyup', function () { closedByEscape = false; });

    combo.addEventListener('click', function () {
      if (isOpen()) { close(); } else { open(); }
    });
    // pressing an option keeps focus on the combobox, so it does not close before the click lands
    list.addEventListener('mousedown', function (event) { event.preventDefault(); });
    list.addEventListener('click', function (event) {
      var item = event.target.closest('[role="option"]');
      if (!item) { return; }
      choose(options.indexOf(item));
      close();
      combo.focus();
    });
    list.addEventListener('mousemove', function (event) {
      var item = event.target.closest('[role="option"]');
      if (item && options.indexOf(item) !== active) { setActive(options.indexOf(item)); }
    });
    combo.addEventListener('blur', close);
    window.addEventListener('resize', function () { if (isOpen()) { place(); } });

    select.addEventListener('menu-refresh', showValue);
    /*
      Back or Forward that reloads the page: the browser puts the choice made before leaving back into
      the select after load, with no event, so the combobox would show the saved value while the form
      sends the other one. Reading the select again when the page is shown keeps them the same,
      and shows the restored choice like the browser's own dropdown does.
    */
    window.addEventListener('pageshow', function () {
      showValue();
      setTimeout(showValue);
    });
    if (select.form) {
      select.form.addEventListener('reset', function () { setTimeout(showValue); });
    }
    showValue();
  }

  document.querySelectorAll('select[data-menu]').forEach(enhance);
}());
