(function () {
  'use strict';

  var landing = document.querySelector('svg.pov');
  if (landing) {
    fitLandingLabels(landing);
    return;
  }

  var road = document.querySelector('.road-frame');
  var svg = road.querySelector('.road');
  var view = svg.viewBox.baseVal;
  var backdrop = svg.querySelector('.road__backdrop > circle');
  var centerX = backdrop.cx.baseVal.value;
  var centerY = backdrop.cy.baseVal.value;
  var header = document.querySelector('.site-header');
  var footer = document.querySelector('.site-footer');
  var card = document.querySelector('.auth');
  var labels = Array.from(svg.querySelectorAll('.road__labels text'));
  var checks = Array.from(svg.querySelectorAll('.road__done circle'));
  var stops = Array.from(svg.querySelectorAll('.road__todo circle'));
  var path = svg.querySelector('#road-walk-path');
  var rest = path.getPointAtLength(path.getTotalLength());
  var ring = svg.querySelector('.road__you-ring');
  var points = stops.map(function (stop) {
    return inkBounds(stop, 0, 0, 1);
  });
  points.push(inkBounds(ring, rest.x, rest.y, 1));
  var finished = checks.map(function (check) {
    var placement = check.parentNode.parentNode.transform.baseVal.getItem(0).matrix;
    return inkBounds(check, placement.e, placement.f, 1.35);
  });
  var fitFrame;
  var clipFrame;

  function inkBounds(element, x, y, expansion) {
    var box = element.getBBox();
    var style = window.getComputedStyle(element);
    var stroke = 0;
    if (style.stroke !== 'none') {
      stroke = parseFloat(style.strokeWidth) / 2;
    }
    var halfWidth = (box.width / 2 + stroke) * expansion;
    var halfHeight = (box.height / 2 + stroke) * expansion;
    x += box.x + box.width / 2;
    y += box.y + box.height / 2;
    return { left: x - halfWidth, right: x + halfWidth, top: y - halfHeight, bottom: y + halfHeight };
  }

  function fit() {
    fitFrame = undefined;
    if (!svg.getClientRects().length) {
      return;
    }

    var top = header.getBoundingClientRect().height;
    var footerHeight = footer.getBoundingClientRect().height;
    var width = road.getBoundingClientRect().width;
    var viewportHeight = window.innerHeight;
    // Use the space common to every scroll position, with room for scroll rounding.
    var bottom = Math.floor(viewportHeight - footerHeight) - .5;
    var height = Math.max(0, bottom - top);
    // Keep the full-window slice as the upper limit for the road scale.
    var maximum = Math.max(width / view.width, viewportHeight / view.height);
    var cardBox;
    var anchorX = width / 2;
    var anchorY = viewportHeight / 2 - top;
    if (card) {
      var rect = card.getBoundingClientRect();
      var root = document.scrollingElement;
      var scrollRange = root.scrollHeight - root.clientHeight;
      var cardTop = rect.top + window.scrollY - top;
      var cardBottom = cardTop + rect.height;
      var gap = 8.05;
      // Keep stops clear of the card throughout its scroll range.
      cardBox = { left: rect.left - gap, right: rect.right + gap,
        top: cardTop - scrollRange - gap, bottom: cardBottom + gap };
      anchorX = (rect.left + rect.right) / 2;
      anchorY = (cardTop + cardBottom) / 2;
    }

    var minimum = 0;
    var details;
    road.classList.add('road-frame--measuring');
    try {
      details = labels.map(function (label) {
        var bounds = inkBounds(label, 0, 0, 1);
        minimum = Math.max(minimum, 9 / (bounds.bottom - bounds.top));
        return bounds;
      }).concat(finished);
    } finally {
      road.classList.remove('road-frame--measuring');
    }
    var parts = points.concat(details);
    var placement = placeRoad(parts, width, height, cardBox, minimum, maximum, anchorX, anchorY);
    var hideDetails = !placement;
    if (!placement) {
      placement = placeRoad(points, width, height, cardBox, minimum, maximum, anchorX, anchorY);
    }
    var hideStops = !placement;
    if (!placement) {
      placement = { scale: maximum, x: anchorX - centerX * maximum, y: anchorY - centerY * maximum };
    }

    if (!road.classList.contains('is-fitted')) {
      updateClip();
      svg.style.width = view.width + 'px';
      svg.style.height = view.height + 'px';
    }
    var y = top + placement.y;
    svg.style.transform = 'translate(' + placement.x + 'px, ' + y + 'px) scale(' + placement.scale + ')';
    road.classList.toggle('road-frame--no-details', hideDetails);
    road.classList.toggle('road-frame--no-stops', hideStops);
    road.classList.add('is-fitted');
  }

  function updateClip() {
    clipFrame = undefined;
    var top = Math.max(0, header.getBoundingClientRect().bottom);
    var viewportHeight = window.innerHeight;
    var bottom = Math.min(viewportHeight, footer.getBoundingClientRect().top);
    road.style.setProperty('--road-top', top + 'px');
    road.style.setProperty('--road-bottom', (viewportHeight - Math.max(top, bottom)) + 'px');

    // Follow the sticky bar while it slides in or out.
    if (header.getAnimations().some(function (animation) {
      return animation.transitionProperty === 'transform' && animation.playState === 'running';
    })) {
      scheduleClip();
    }
  }

  function placeRoad(parts, width, height, cardBox, minimum, maximum, anchorX, anchorY) {
    var left = Infinity;
    var right = -Infinity;
    var top = Infinity;
    var bottom = -Infinity;
    parts.forEach(function (part) {
      left = Math.min(left, part.left);
      right = Math.max(right, part.right);
      top = Math.min(top, part.top);
      bottom = Math.max(bottom, part.bottom);
    });

    var x = { low: [{ edge: left, offset: .05 }], high: [{ edge: right, offset: width - .05 }] };
    var y = { low: [{ edge: top, offset: .05 }], high: [{ edge: bottom, offset: height - .05 }] };
    var limit = Math.min(maximum, (width - .1) / (right - left), (height - .1) / (bottom - top));
    var best;

    function aligned(axis, scale, target) {
      var low = -Infinity;
      var high = Infinity;
      axis.low.forEach(function (bound) { low = Math.max(low, bound.offset - scale * bound.edge); });
      axis.high.forEach(function (bound) { high = Math.min(high, bound.offset - scale * bound.edge); });
      return Math.max(low, Math.min(target, high));
    }

    /*
    Each side of the card adds an origin bound of the form offset - scale * edge.
    Intersect it with the opposite bounds to keep the full range of possible scales.
    */
    function separate(axis, side, bound, low, high) {
      var lower = axis.low;
      var higher = axis.high;
      var opposite = lower;
      if (side === lower) {
        opposite = higher;
      }
      for (var i = 0; i < opposite.length; i++) {
        var edge = bound.edge - opposite[i].edge;
        var space = bound.offset - opposite[i].offset;
        if (side === lower) {
          edge = -edge;
          space = -space;
        }
        if (edge > 0) {
          high = Math.min(high, space / edge);
        } else if (edge < 0) {
          low = Math.max(low, space / edge);
        } else if (space < 0) {
          return;
        }
      }
      side.push(bound);
      search(low, high);
      side.pop();
    }

    function search(low, high) {
      if (high <= 0 || high < low || (best && high < best.scale)) {
        return;
      }

      var targetX = anchorX - centerX * high;
      var targetY = anchorY - centerY * high;
      var originX = aligned(x, high, targetX);
      var originY = aligned(y, high, targetY);

      if (cardBox) {
        // A conflicting part must clear at least one side of the card.
        var epsilon = .000001;
        var conflict = parts.find(function (part) {
          return originX + part.left * high < cardBox.right - epsilon &&
            originX + part.right * high > cardBox.left + epsilon &&
            originY + part.top * high < cardBox.bottom - epsilon &&
            originY + part.bottom * high > cardBox.top + epsilon;
        });
        if (conflict) {
          separate(x, x.high, { edge: conflict.right, offset: cardBox.left }, low, high);
          separate(x, x.low, { edge: conflict.left, offset: cardBox.right }, low, high);
          separate(y, y.high, { edge: conflict.bottom, offset: cardBox.top }, low, high);
          separate(y, y.low, { edge: conflict.top, offset: cardBox.bottom }, low, high);
          return;
        }
      }

      var distance = Math.hypot(originX - targetX, originY - targetY);
      if (!best || high > best.scale || distance < best.distance) {
        best = { scale: high, x: originX, y: originY, distance: distance };
      }
    }

    search(minimum, limit);
    return best;
  }

  function scheduleFit() {
    if (fitFrame === undefined) {
      fitFrame = window.requestAnimationFrame(fit);
    }
    scheduleClip();
  }

  function scheduleClip() {
    if (clipFrame === undefined) {
      clipFrame = window.requestAnimationFrame(updateClip);
    }
  }

  document.fonts.ready.then(function () {
    fit();
    var observer = new ResizeObserver(scheduleFit);
    observer.observe(document.body);
    observer.observe(header);
    observer.observe(footer);
    if (card) {
      observer.observe(card);
    }
    window.addEventListener('resize', scheduleFit);
    window.addEventListener('scroll', scheduleClip, { passive: true });
    header.addEventListener('transitionrun', scheduleClip);
    header.addEventListener('transitionend', scheduleClip);
    header.addEventListener('transitioncancel', scheduleClip);
  });

  function fitLandingLabels(svg) {
    var screen = svg.querySelector('.pov__laptop rect[fill="url(#pov-screen)"]');
    var labels = Array.from(svg.querySelectorAll('.pov__labels text'));

    var reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
    var labelFrame;

    function isRunning() {
      return !reducedMotion.matches && !svg.classList.contains('is-paused');
    }

    function fitLabels() {
      labelFrame = undefined;
      if (!isRunning()) {
        return;
      }

      var art = svg.getBoundingClientRect();
      var display = screen.getBoundingClientRect();
      var left = Math.max(0, art.left, display.left);
      var top = Math.max(0, art.top, display.top);
      var right = Math.min(window.innerWidth, art.right, display.right);
      var bottom = Math.min(window.innerHeight, art.bottom, display.bottom);

      labels.forEach(function (label) {
        var bounds = label.getBoundingClientRect();
        var fits = bounds.left >= left && bounds.right <= right &&
          bounds.top >= top && bounds.bottom <= bottom;
        if (fits) {
          label.style.opacity = '1';
        } else {
          label.style.opacity = '0';
        }
      });
      labelFrame = window.requestAnimationFrame(fitLabels);
    }

    function updateLabelLoop() {
      if (!isRunning()) {
        if (labelFrame !== undefined) {
          window.cancelAnimationFrame(labelFrame);
          labelFrame = undefined;
        }
        if (reducedMotion.matches) {
          labels.forEach(function (label) {
            label.style.removeProperty('opacity');
          });
        }
      } else if (labelFrame === undefined) {
        fitLabels();
      }
    }

    var pauseObserver = new MutationObserver(updateLabelLoop);
    pauseObserver.observe(svg, { attributes: true, attributeFilter: ['class'] });
    reducedMotion.addEventListener('change', updateLabelLoop);
    updateLabelLoop();
  }
}());
