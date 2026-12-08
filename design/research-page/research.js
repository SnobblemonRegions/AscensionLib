/* The Research Journal page (ResearchWeb.java sends 'researchView'). Read-only: it only ever asks for its data. Server text goes in with textContent. */
(function () {
  'use strict';
  var $ = A.$, el = A.el, text = A.text;
  var MAX = 200, H = 262, GATES = [10, 40, 100, 200], PER_SHELF = 7;
  var TYPE = {
    normal: '#cfc6a4', fire: '#ff7a3d', water: '#4f9cf0', grass: '#6cc35a', electric: '#ffd23f', ice: '#8fe0ec', fighting: '#d0573e', poison: '#a95fcf',
    ground: '#d9a55b', flying: '#9fb4f5', psychic: '#ff6f9f', bug: '#a6c43a', rock: '#b9a25a', ghost: '#7a68b8', dragon: '#6a5cf0', dark: '#6b5a4e',
    steel: '#9fb3c4', fairy: '#ff9fd0'
  };
  var UNKNOWN = '#9aa79e';
  var KIND = { quick: 'quick study', standard: 'standard study', analysis: 'boss analysis' };
  var SERUM = { floor_serum: '#3ccf91', focus_serum: '#a66cff', prime_serum: '#ffc531' };

  var view = null, picked = null, shelf = 0, offset = 0, seen = loadSeen(), gains = {}, firstDraw = true, pourTimers = [];

  // ---- colours ------------------------------------------------------------------------------------------------------------------------------
  function mix(hex, toward, t) {
    var a = parseInt(hex.slice(1), 16), b = parseInt(toward.slice(1), 16), out = '#';
    for (var s = 16; s >= 0; s -= 8) {
      var c = Math.round(((a >> s) & 255) * (1 - t) + ((b >> s) & 255) * t);
      out += (c < 16 ? '0' : '') + c.toString(16);
    }
    return out;
  }
  /** A species' colour: its type, lighter for earlier stages, a step darker for each sibling in a branching stage (Eevee's line). */
  function colourOf(stage, stageIndex, stages, sibling) {
    var base = TYPE[stage.type] || UNKNOWN;
    var c = mix(base, '#ffffff', Math.max(0, (stages - 1 - stageIndex) * 0.2));
    return sibling ? mix(c, '#1f2440', Math.min(0.4, sibling * 0.1)) : c;
  }
  function flat(f) {
    var out = [];
    f.stages.forEach(function (stage, i) { stage.forEach(function (s, j) { out.push({ s: s, colour: colourOf(s, i, f.stages.length, j) }); }); });
    return out;
  }

  // ---- what the player saw last time (kept in the page's own storage; a failure only means no "new" badges) ------------------------------------
  function loadSeen() { try { return JSON.parse(localStorage.getItem('ascensionlib.research.seen') || '{}') || {}; } catch (e) { return {}; } }
  function saveSeen() {
    var out = {};
    view.families.forEach(function (f) { if (f.known) out[f.id] = f.points; });
    try { localStorage.setItem('ascensionlib.research.seen', JSON.stringify(out)); } catch (e) { /* private storage off: no badges next time */ }
  }

  // ---- header -------------------------------------------------------------------------------------------------------------------------------
  function chips() {
    var box = $('chips'); box.innerHTML = '';
    var add = function (label, strong) { var c = el('span', 'chip'); if (strong != null) { c.appendChild(el('b', null, strong)); c.appendChild(document.createTextNode(' ')); } c.appendChild(document.createTextNode(label)); box.appendChild(c); };
    add(view.identified === 1 ? 'family' : 'families', view.identified);
    add('top level', 'L' + view.top);
    add(view.samples === 1 ? 'Boss Sample' : 'Boss Samples', view.samples);
    add(view.drives === 1 ? 'Data Drive' : 'Data Drives', view.drives);
  }

  // ---- the hero jar and its tag ---------------------------------------------------------------------------------------------------------------
  function critterSvg(colour) {
    var ns = 'http://www.w3.org/2000/svg', svg = document.createElementNS(ns, 'svg');
    svg.setAttribute('viewBox', '0 0 16 16'); svg.setAttribute('aria-hidden', 'true');
    [['M3 2h2v2h6V2h2v2h1v9h-1v2h-3v-2H6v2H3v-2H2V4h1z', colour], ['M5 7h2v2H5zM9 7h2v2H9z', '#fbfdff'], ['M6 8h1v1H6zM10 8h1v1h-1z', '#1f2440']]
      .forEach(function (p, i) { var path = document.createElementNS(ns, 'path'); path.setAttribute('d', p[0]); path.setAttribute('fill', p[1]); if (!i) { path.setAttribute('stroke', '#1f2440'); path.setAttribute('stroke-width', '.5'); } svg.appendChild(path); });
    return svg;
  }
  /** The family's picture: the latest stage the player has researched, from CobblemonCards; a pixel critter until (or unless) it arrives. */
  function critter(f, parts) {
    var box = $('critter'); box.innerHTML = '';
    var best = null;
    parts.forEach(function (p) { if (p.s.points > 0 && p.s.species) best = p; });
    box.appendChild(critterSvg(f.known && best ? best.colour : '#7d8a83'));
    if (!best) return;
    var holder = A.sprite(best.s.species, 1.5, function (img) { if (picked === f.id) { box.innerHTML = ''; box.appendChild(img); } });
    holder.style.display = 'none';
  }
  function hero(f, animate) {
    pourTimers.forEach(clearTimeout); pourTimers = [];
    var parts = flat(f), liquid = $('liquid'), ticks = $('ticks');
    liquid.innerHTML = ''; ticks.innerHTML = '';
    $('heroGlass').classList.toggle('fog', !f.known);
    var acc = 0, layers = [];
    parts.forEach(function (p) {
      if (p.s.points <= 0) return;
      var px = p.s.points / MAX * H, d = el('div', 'layer');
      d.style.bottom = acc + 'px'; d.style.height = px + 'px'; d.style.background = p.colour;
      liquid.appendChild(d); layers.push({ el: d, from: acc, px: px, colour: p.colour }); acc += px;
    });
    var surface = acc;
    $('bubbles').style.height = surface + 'px'; $('bubbles').style.setProperty('--h', Math.max(30, surface) + 'px');
    $('bubbles').classList.toggle('on', surface > 30);
    var tickEls = GATES.map(function (g, i) {
      var t = el('div', 'tick' + (f.points >= g ? ' lit' : '')); t.style.bottom = (g / MAX * H) + 'px';
      t.appendChild(el('span', null, 'L' + (i + 1))); ticks.appendChild(t); return t;
    });
    var cr = $('critter');
    cr.style.bottom = Math.max(10, Math.min(surface - 30, H - 60)) + 'px';
    critter(f, parts);
    tag(f, parts);
    if (animate && !calm()) pour(layers, tickEls, f, surface);
    else cr.classList.add('bob');
  }

  /**
   * The pour: the lid tips, a stream falls, each species' layer rises in turn in its own colour, and every level mark stamps on as the liquid
   * passes it; the critter rides the surface up. Web Animations, so a new pick interrupts it cleanly.
   */
  function pour(layers, tickEls, f, surface) {
    var lid = $('heroLid'), stream = $('stream'), cr = $('critter');
    cr.classList.remove('bob');
    GATES.forEach(function (g, i) { if (f.points >= g) tickEls[i].classList.remove('lit'); });
    var t = 160, ease = 'cubic-bezier(0.16, 1, 0.3, 1)', total = 0;
    layers.forEach(function (L) { total += Math.max(220, L.px / H * 1400); });
    lid.animate([{ transform: 'none' }, { transform: 'translate(-6px,-14px) rotate(-16deg)', offset: 0.12 }, { transform: 'translate(-6px,-14px) rotate(-16deg)', offset: 0.88 }, { transform: 'none' }],
      { duration: t + total + 260, easing: 'ease-in-out' });
    if (layers.length) {
      stream.style.height = (40 + H - surface) + 'px';
      stream.animate([{ opacity: 1, transform: 'scaleY(0)' }, { opacity: 1, transform: 'scaleY(1)', offset: 0.06 }, { opacity: 1, transform: 'scaleY(1)', offset: 0.94 }, { opacity: 0, transform: 'scaleY(1)' }],
        { duration: total, delay: t, fill: 'backwards' });
    }
    cr.animate([{ transform: 'translateY(' + Math.max(0, surface - 20) + 'px)', opacity: 0 }, { opacity: 1, offset: 0.2 }, { transform: 'none', opacity: 1 }],
      { duration: total, delay: t, easing: ease, fill: 'backwards' });
    layers.forEach(function (L) {
      var dur = Math.max(220, L.px / H * 1400), start = t;
      pourTimers.push(setTimeout(function () { stream.style.setProperty('--c', L.colour); }, start));
      L.el.animate([{ transform: 'scaleY(0)' }, { transform: 'scaleY(1)' }], { duration: dur, delay: start, easing: 'cubic-bezier(0.33, 0, 0.2, 1)', fill: 'backwards' });
      GATES.forEach(function (g, i) {
        var y = g / MAX * H;
        if (f.points >= g && y > L.from - 0.01 && y <= L.from + L.px + 0.01) {
          var at = start + dur * Math.min(1, (y - L.from) / L.px);
          pourTimers.push(setTimeout(function () { tickEls[i].classList.add('lit', 'stamp'); }, at));
        }
      });
      t += dur;
    });
    pourTimers.push(setTimeout(function () { cr.classList.add('bob'); }, t + 200));
  }

  function tag(f, parts) {
    text($('famName'), f.name);
    text($('famLevel'), f.known ? 'Level ' + f.level : 'L0');
    var gain = gains[f.id] || 0;
    $('famGain').hidden = !gain; text($('famGain'), '+' + gain + ' since last look');
    text($('famPoured'), f.points + ' of ' + MAX + ' poured' + (f.level < 4 ? ' · ' + f.toNext + ' to level ' + (f.level + 1) : ''));
    var rows = $('famRows'); rows.innerHTML = '';
    var dense = parts.length > 4;
    rows.classList.toggle('dense', dense);
    parts.forEach(function (p) {
      var r = el('div', 'srow'), sw = el('i', 'swatch');
      sw.style.background = p.s.name ? p.colour : '#dfe6ee';
      r.appendChild(sw);
      r.appendChild(el('span', 'nm' + (p.s.name ? '' : ' hid'), p.s.name || 'Unknown stage'));
      var full = p.s.points >= p.s.cap, note = el('span', 'note' + (full ? ' full' : ''));
      note.appendChild(document.createTextNode(dense ? p.s.points + '/' + p.s.cap : p.s.points + ' / ' + p.s.cap + (full ? ' full' : '')));
      if (!full && !dense) note.appendChild(el('small', null, ' · ' + (p.s.cap - p.s.points) + ' to pour'));
      r.appendChild(note); rows.appendChild(r);
    });
    text($('famNext'), f.next);
    var tg = $('tag');
    if (!calm()) { tg.classList.remove('swing'); void tg.offsetWidth; tg.classList.add('swing'); }
  }

  function emptyHero() {
    $('liquid').innerHTML = ''; $('ticks').innerHTML = ''; $('critter').innerHTML = ''; $('bubbles').classList.remove('on');
    $('heroGlass').classList.remove('fog');
    GATES.forEach(function (g, i) { var t = el('div', 'tick'); t.style.bottom = (g / MAX * H) + 'px'; t.appendChild(el('span', null, 'L' + (i + 1))); $('ticks').appendChild(t); });
    text($('famName'), 'An empty shelf'); text($('famLevel'), 'L0'); $('famGain').hidden = true;
    text($('famPoured'), 'Nothing poured yet.');
    var rows = $('famRows'); rows.innerHTML = '';
    rows.appendChild(el('p', 'poured', 'Every evolution family has a jar worth 200 points. Each species fills its own share, so a family is only full once every stage is studied.'));
    text($('famNext'), 'Win a raid, search a Laboratory or study a Pokemon at a Research Bench to fill your first jar.');
  }

  // ---- the shelf ------------------------------------------------------------------------------------------------------------------------------
  function shelfRow(dir) {
    var row = $('shelfRow'); row.innerHTML = '';
    var fams = view.families, pages = Math.max(1, Math.ceil(fams.length / PER_SHELF));
    shelf = Math.min(shelf, pages - 1);
    fams.slice(shelf * PER_SHELF, shelf * PER_SHELF + PER_SHELF).forEach(function (f) { row.appendChild(miniJar(f)); });
    if (!fams.length) { var e = el('div', 'jarbtn empty'); e.appendChild(el('span', 'badge', ' ')); var m = el('span', 'mini'); m.appendChild(el('span', 'lid')); m.appendChild(el('span', 'glass')); e.appendChild(m); e.appendChild(el('span', 'lbl', 'empty')); row.appendChild(e); }
    $('shelfNav').hidden = pages < 2;
    text($('pageNo'), (shelf + 1) + ' / ' + pages);
    $('prev').disabled = shelf === 0; $('next').disabled = shelf >= pages - 1;
    if (dir && !calm()) { row.style.setProperty('--dir', dir); row.classList.remove('slide'); void row.offsetWidth; row.classList.add('slide'); }
    var cap = 'Fed by the Bench, raids and Laboratories. Click a jar to read it.';
    if (view.more > 0) cap += ' ' + view.more + ' more not shown.';
    text($('caption'), cap);
  }
  function miniJar(f) {
    var b = el('button', 'jarbtn' + (f.id === picked ? ' sel' : '')), gain = gains[f.id] || 0;
    b.setAttribute('aria-label', 'Show the ' + f.name + ', ' + f.points + ' of ' + MAX);
    b.setAttribute('aria-pressed', f.id === picked ? 'true' : 'false');
    var near = f.known && f.level < 4 && f.toNext <= 5, badge;
    if (f.level >= 4) badge = el('span', 'badge full', 'FULL');
    else if (gain) badge = el('span', 'badge new', '+' + gain + ' NEW');
    else if (near) badge = el('span', 'badge near', f.toNext + ' TO GO!');
    else if (!f.known) badge = el('span', 'badge q', '?');
    else badge = el('span', 'badge', ' ');
    b.appendChild(badge);
    var mini = el('span', 'mini'); mini.appendChild(el('span', 'lid'));
    var glass = el('span', 'glass' + (f.known ? '' : ' fog')), acc = 0;
    flat(f).forEach(function (p) {
      if (p.s.points <= 0) return;
      var px = p.s.points / MAX * 72, l = el('span', 'layer');
      l.style.bottom = acc + 'px'; l.style.height = px + 'px'; l.style.background = p.colour; glass.appendChild(l); acc += px;
    });
    mini.appendChild(glass); b.appendChild(mini);
    var short = f.known ? f.name.replace(/ family$/, '') : '???';
    b.appendChild(el('span', 'lbl', short + ' L' + f.level));
    b.addEventListener('click', function () { pick(f.id, b); });
    return b;
  }
  function pick(id, btn) {
    if (!view) return;
    var f = find(id); if (!f) return;
    var again = picked === id;
    picked = id;
    Array.prototype.forEach.call($('shelfRow').children, function (c) { c.classList.remove('sel'); c.setAttribute('aria-pressed', 'false'); });
    if (btn) { btn.classList.add('sel'); btn.setAttribute('aria-pressed', 'true'); if (!calm()) { btn.classList.remove('hop'); void btn.offsetWidth; btn.classList.add('hop'); } }
    if (!again) hero(f, true);
  }
  function find(id) { for (var i = 0; i < view.families.length; i++) if (view.families[i].id === id) return view.families[i]; return null; }

  // ---- the Bench ------------------------------------------------------------------------------------------------------------------------------
  function clock(ms) {
    var s = Math.max(0, Math.ceil(ms / 1000)), h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60), sec = s % 60;
    return h > 0 ? h + 'h ' + (m < 10 ? '0' : '') + m + 'm' : m + ':' + (sec < 10 ? '0' : '') + sec;
  }
  function span(ms) { var m = Math.max(1, Math.ceil(ms / 60000)), h = Math.floor(m / 60); return h > 0 ? h + 'h ' + (m % 60) + 'm' : m + 'm'; }
  var bench = null;
  function drawBench() {
    var w = $('benchWindow'); w.innerHTML = ''; bench = null;
    var s = view.study;
    if (!s) {
      $('lamp').className = 'lamp'; text($('lampWord'), 'idle');
      w.appendChild(el('p', 'idle', 'No study running. A Pokemon on a Research Bench stays yours, locked in your party or PC, until it is collected or recalled.'));
      return;
    }
    var who = el('div', 'who wobble'); who.appendChild(critterSvg('#7fa6f5'));
    var spr = A.sprite(s.species, 1.5, function (img) { who.innerHTML = ''; who.appendChild(img); }); spr.style.display = 'none';
    var info = el('div', 'info');
    info.appendChild(el('div', 'what', s.name));
    info.appendChild(el('div', 'kind', KIND[s.kind] || s.kind));
    var time = el('div', 'time'), cap = el('div', 'cap'), fill = el('i');
    var type = null; view.families.forEach(function (f) { flat(f).forEach(function (p) { if (p.s.species === s.species) type = p.colour; }); });
    fill.style.setProperty('--c', type || '#4a6fd1');
    cap.appendChild(fill); info.appendChild(time); info.appendChild(cap);
    w.appendChild(who); w.appendChild(info);
    bench = { s: s, time: time, cap: cap, fill: fill, ready: null };
    tickBench();
  }
  function tickBench() {
    if (!bench) return;
    var now = Date.now() + offset, s = bench.s, left = s.ends - now, ready = left <= 0;
    var frac = Math.max(0, Math.min(1, (now - s.started) / Math.max(1, s.ends - s.started)));
    bench.fill.style.width = (ready ? 100 : Math.max(4, frac * 100)) + '%';
    bench.cap.className = 'cap ' + (ready ? 'ready' : 'run');
    text(bench.time, ready ? 'READY' : clock(left));
    if (bench.ready !== ready) {
      if (bench.ready === false && ready && !calm()) { bench.time.classList.remove('pop'); void bench.time.offsetWidth; bench.time.classList.add('pop'); }
      bench.ready = ready;
      bench.time.classList.toggle('ready', ready);
      $('lamp').className = 'lamp ' + (ready ? 'ready' : 'run');
      text($('lampWord'), ready ? 'ready to collect' : 'studying');
    }
  }

  // ---- the serum rack ---------------------------------------------------------------------------------------------------------------------
  function drawRack() {
    var vials = $('vials'), labels = $('vlabels'); vials.innerHTML = ''; labels.innerHTML = '';
    view.serums.forEach(function (k, gi) {
      var g = el('div', 'vgroup' + (k.open ? '' : ' locked')), left = Math.max(0, k.limit - k.used);
      for (var i = 0; i < k.limit; i++) {
        var w = el('span', 'vwrap'), v = el('i', 'vial' + (i < left && k.open ? ' glint' : ' used'));
        v.style.setProperty('--c', SERUM[k.id] || '#3ccf91'); v.style.setProperty('--d', (gi * 0.6 + i * 0.18) + 's');
        w.appendChild(el('span', 'vcap')); w.appendChild(v); g.appendChild(w);
      }
      if (k.held > 0) g.appendChild(el('span', 'held', k.held + ' held'));
      g.title = k.name + ' Serum: ' + (k.open ? left + ' of ' + k.limit + ' crafts left this ' + k.period : 'the recipe opens at level ' + k.level + ' on any family');
      vials.appendChild(g);
      labels.appendChild(el('span', null, k.open ? k.name + ' · ' + left + (k.period === 'week' ? ' / week' : ' today') : k.name + ' · L' + k.level));
    });
    var armed = $('armed');
    armed.hidden = !view.armed.length;
    text(armed, view.armed.length + ' armed');
    armed.title = view.armed.map(function (a) { return a.kind.replace('_serum', '') + ' on ' + a.name; }).join(', ');
    tickRack();
  }
  function tickRack() {
    if (!view) return;
    var now = Date.now() + offset, day = null;
    view.serums.forEach(function (k) { if (k.period === 'day') day = k.resets; });
    text($('refill'), day ? 'refills in ' + span(day - now) : '');
  }

  // ---- the sample cooler ------------------------------------------------------------------------------------------------------------------
  function drawCooler() {
    var box = $('frost'); box.innerHTML = '';
    if (!view.boss.length) { box.appendChild(el('p', 'idle', 'No boss research yet. Every won raid gives a Boss Sample; analyse it at the Bench to raise your catch chance.')); return; }
    view.boss.forEach(function (b) {
      var nm = el('span', 'nm', b.name);
      if (b.samples) nm.appendChild(el('small', null, ' ×' + b.samples));
      nm.title = b.name + ': boss research ' + b.percent + '%' + (b.samples ? ', ' + b.samples + ' Boss Sample' + (b.samples === 1 ? '' : 's') + ' held' : '');
      var cap = el('div', 'cap'), fill = el('i');
      fill.style.width = Math.max(b.percent ? 4 : 0, b.percent) + '%'; if (b.percent >= 100) fill.style.borderRight = '0';
      fill.style.setProperty('--c', b.percent >= 100 ? '#9ccc65' : '#4a6fd1');
      cap.appendChild(fill);
      box.appendChild(nm); box.appendChild(cap); box.appendChild(el('span', 'mult', '×' + b.multiplier));
    });
  }

  // ---- data ---------------------------------------------------------------------------------------------------------------------------------
  function calm() { return document.documentElement.classList.contains('calm') || (window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches); }

  A.on('researchView', function (v) {
    view = v; offset = v.now - Date.now();
    gains = {};
    v.families.forEach(function (f) { if (f.known && seen[f.id] != null && f.points > seen[f.id]) gains[f.id] = f.points - seen[f.id]; });
    if (!picked || !find(picked)) {
      picked = null;
      // open on the family that grew most since the last look, else the most researched
      var best = 0; v.families.forEach(function (f) { if ((gains[f.id] || 0) > best) { best = gains[f.id]; picked = f.id; } });
      if (!picked && v.families.length) picked = v.families[0].id;
      for (var i = 0; i < v.families.length; i++) if (v.families[i].id === picked) shelf = Math.floor(i / PER_SHELF);
    }
    chips(); shelfRow(0); drawBench(); drawRack(); drawCooler();
    var f = picked && find(picked);
    if (!f) emptyHero();
    else if (firstDraw) setTimeout(function () { var g = find(picked); if (g) hero(g, true); }, 280);   // let the calm setting and the pictures arrive first
    else hero(f, false);
    firstDraw = false;
    text($('notice'), '');
    saveSeen();
  });

  $('prev').addEventListener('click', function () { if (shelf > 0) { shelf--; shelfRow(-1); } });
  $('next').addEventListener('click', function () { shelf++; shelfRow(1); });
  $('close').addEventListener('click', function () { A.send('close'); });
  document.addEventListener('keydown', function (e) {
    if (!view || !view.families.length) return;
    if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
      var i = 0; view.families.forEach(function (f, n) { if (f.id === picked) i = n; });
      i = Math.max(0, Math.min(view.families.length - 1, i + (e.key === 'ArrowRight' ? 1 : -1)));
      var page = Math.floor(i / PER_SHELF);
      if (page !== shelf) { var dir = page > shelf ? 1 : -1; shelf = page; shelfRow(dir); }
      var btn = $('shelfRow').children[i % PER_SHELF];
      pick(view.families[i].id, btn); if (btn) btn.focus();
    }
  });
  setInterval(function () { tickBench(); tickRack(); }, 1000);
  document.addEventListener('visibilitychange', function () { document.documentElement.classList.toggle('paused', document.hidden); });

  A.ready('ascension_research_ready', function () { return !!view; }, $('notice'));
})();
