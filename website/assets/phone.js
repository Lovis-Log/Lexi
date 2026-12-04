function applyLexiCopy(root, language) {
  const dict = lexiCopy[language];
  root.querySelectorAll('[data-i18n], [data-label], [data-placeholder], [data-alt]').forEach((element) => {
    const { i18n, label, placeholder, alt } = element.dataset;
    if (i18n) {
      if (i18n === 'heroTitle' || i18n === 'heroDesc') element.innerHTML = dict[i18n];
      else element.textContent = dict[i18n];
    }
    if (label) element.setAttribute('aria-label', dict[label]);
    if (placeholder) element.placeholder = dict[placeholder];
    if (alt) element.alt = dict[alt];
  });
}

const lexiPhone = (() => {
  const $ = (id) => document.getElementById(id);
  const screen = $('deviceScreen');
  const content = screen.querySelector('.app-content');
  const query = $('phoneQueryInput');
  const context = $('phoneCtxInput');
  const resultCard = $('lookupResultCard');
  const library = $('libItemsContainer');
  const saved = [
    { term: 'resilient', definition: '有韧性的；能迅速恢复的', type: 'word' },
    { term: 'sleep on it', definition: '把决定留到明天再想', type: 'phrase' },
    { term: 'We need to iron out the details.', definition: '我们需要把细节问题解决好。', type: 'sentence' },
    { term: '洗发水', definition: 'shampoo', type: 'zh_vocab' }
  ];
  const translations = {
    'They argued but soon made up.': '他们吵了一架，但很快就和好了。',
    "Let's sleep on it tonight.": '我们今晚想一想，明天再决定吧。',
    'We need to iron out the details.': '我们需要把细节问题解决好。',
    'She is remarkably resilient.': '她适应力很强。'
  };
  const typeKeys = {word:'tagWord', phrase:'tagPhrase', sentence:'libSent', zh_vocab:'zhVocab', zh_idiom:'zhIdiom', zh_sentence:'libSent'};
  function day(offset) {
    const date = new Date();
    date.setDate(date.getDate() + offset);
    return date.getFullYear() + '-' + String(date.getMonth() + 1).padStart(2,'0') + '-' + String(date.getDate()).padStart(2,'0');
  }
  saved.forEach((item, index) => { item.date = day(index < 2 ? 0 : -1); });
  const history = Object.keys(lookupSamples).map((term, index) => ({term, context: '', date:day(index < 2 ? 0 : -1)}));
  const historyDays = new Set();
  const libraryDays = new Set();
  const linked = new Map();
  for (const [sentence, sample] of Object.entries(lookupSamples)) {
    linked.set(sample.headword, {title:sample.headword, definition:sample.meaning, ipa:sample.ipa, example:sentence});
    for (const part of sample.parts) {
      if (part.term && !linked.has(part.term)) linked.set(part.term, {title:part.term, definition:part.meaning, ipa:part.ipa, example:sentence});
    }
  }
  linked.set('洗发水', {title:'洗发水', definition:'shampoo', ipa:'US /ʃæmˈpuː/ · UK /ʃæmˈpuː/', example:'I ran out of shampoo.'});

  let language = 'zh';
  let currentTab = 'lookup';
  let lookup = null;
  let filter = 'all';
  let subtype = '';
  let reviewed = 0;
  let ota = 'idle';
  let ocrIndex = 0;
  const cards = [
    {term:'sleep on it', mode:'express', front:'这件事我得再考虑一下，晚点回复你。', back:'Let me sleep on it and get back to you later.', note:'sleep on it · get back to sb'},
    {term:'resilient', mode:'word', front:'resilient', back:'有韧性的；能迅速恢复的', note:'She is remarkably resilient.'},
    {term:'We need to iron out the details.', mode:'express', front:'我们需要在周五前把细节问题敲定。', back:'We need to iron out the details before Friday.', note:'iron out · 消除分歧/解决'},
    {term:'洗发水', mode:'express', front:'洗发水', back:'shampoo', note:'I ran out of shampoo.'}
  ];
  let queue = cards.slice();

  const tr = (zh, en) => language === 'zh' ? zh : en;
  const t = key => lexiCopy[language][key];
  function element(tag, text, className) {
    const node = document.createElement(tag);
    if (text) node.textContent = text;
    if (className) node.className = className;
    return node;
  }

  function button(text, className, action) {
    const node = element('button', text, className);
    node.type = 'button';
    node.addEventListener('click', action);
    return node;
  }

  function selectControl(control, selector) {
    screen.querySelectorAll(selector).forEach(other => {
      const active = other === control;
      other.classList.toggle('active', active);
      other.setAttribute('aria-pressed', String(active));
    });
  }

  function accordion(content, control = null, expanded = false) {
    const panel = element('div', '', 'accordion-panel');
    const clip = element('div', '', 'accordion-clip');
    content.before(panel);
    panel.append(clip);
    clip.append(content);
    function setOpen(open) {
      panel.classList.toggle('open', open);
      clip.inert = !open;
      if (control) control.setAttribute('aria-expanded', String(open));
    }
    setOpen(expanded);
    return {setOpen, get open() { return panel.classList.contains('open'); }};
  }

  const recentFold = accordion($('recentList'), $('toggleRecentBtn'));
  const contextFold = accordion($('ctxInputWrap'), $('toggleCtxBtn'));
  const limitFold = accordion($('dailyLimitOptions'), null, true);
  const overviewFold = accordion($('libraryOverviewText'), $('libraryOverviewToggle'));
  $('libraryOverviewToggle').addEventListener('click', () => overviewFold.setOpen(!overviewFold.open));

  const nav = screen.querySelector('.floating-nav');
  const reducedMotion = matchMedia('(prefers-reduced-motion: reduce)');
  let view = 'lookup';
  let transition = [];
  let resultStack = [];
  let historyManaging = false;
  let libraryManaging = false;
  let reviewEnabled = true;
  const slideTiming = {duration:220,easing:'cubic-bezier(.2,0,0,1)'};

  function showView(next, reverse = false, animate = true) {
    const from = $('panel-' + view);
    const to = $('panel-' + next);
    transition.forEach(animation => animation.cancel());
    transition = [];
    screen.querySelectorAll('.phone-panel').forEach(panel => {
      panel.classList.toggle('active', panel === to);
      panel.classList.remove('leaving');
      panel.inert = panel !== to;
    });
    if (from !== to && animate && !reducedMotion.matches) {
      const toward = reverse ? -100 : 100;
      from.classList.add('leaving');
      transition = [
        from.animate([{transform:'translateX(0)'},{transform:'translateX(' + -toward + '%)'}], slideTiming),
        to.animate([{transform:'translateX(' + toward + '%)'},{transform:'translateX(0)'}], slideTiming)
      ];
      transition[0].addEventListener('finish', () => from.classList.remove('leaving'), {once:true});
    }
    view = next;
    screen.dataset.view = view;
    screen.classList.toggle('managing-library', view === 'library' && libraryManaging);
  }

  function updateNav() {
    const controls = [...nav.querySelectorAll('.phone-tab')].filter(control => !control.inert);
    const current = controls.find(control => control.dataset.tab === currentTab);
    selectControl(current, '.phone-tab');
    screen.style.setProperty('--nav-active', controls.indexOf(current));
    screen.style.setProperty('--nav-count', controls.length);
  }

  function switchTab(tab, animate = true) {
    if (tab === 'review' && !reviewEnabled) tab = 'lookup';
    const old = currentTab;
    currentTab = tab;
    updateNav();
    if (tab === 'lookup') resetHome();
    else if (tab === 'library') setLibraryManage(false);
    const order = ['lookup','review','library','settings'];
    showView(tab, order.indexOf(tab) < order.indexOf(old), animate);
  }
  nav.querySelectorAll('.phone-tab').forEach(tab => tab.addEventListener('click', () => {
    if (tab.dataset.tab === 'lookup' || tab.dataset.tab !== currentTab) switchTab(tab.dataset.tab);
  }));

  function readAloud(text) {
    if (!('speechSynthesis' in window)) {
      showLexiToast(tr('浏览器暂不支持朗读。', 'Speech is unavailable in this browser.'));
      return;
    }
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.lang = 'en-US';
    window.speechSynthesis.cancel();
    window.speechSynthesis.speak(utterance);
  }

  function renderLookup() {
    resultCard.replaceChildren();
    resultCard.hidden = !lookup;
    const spelling = $('spellingNotice');
    spelling.hidden = !lookup?.original;
    spelling.replaceChildren();
    if (!lookup) return;
    if (lookup.original) {
      spelling.append(element('strong',tr('已为你改查「' + lookup.term + '」','Switched to “' + lookup.term + '”')),
        button(tr('仍然搜索「' + lookup.original + '」','Search for “' + lookup.original + '” anyway'),'ctx-link',() => runLookup(lookup.original,lookup.context,false)));
    }
    if (!lookup.title) {
      resultCard.append(element('p', t('noPreview')));
      return;
    }
    const {term, title, definition, ipa, type, parts, example} = lookup;
    resultCard.append(element('span', t(typeKeys[type]), 'result-tag'));
    const header = element('div', '', 'result-heading');
    const heading = element('h3');
    if (parts) {
      for (const part of parts) {
        if (!part.term) heading.append(part.text);
        else heading.append(button(part.text, part.className, () => runLookup(part.term, term)));
      }
    } else heading.textContent = title;
    const savedAt = saved.findIndex(item => item.term === term && (item.context || '') === (lookup.context || ''));
    const save = button(savedAt >= 0 ? tr('已加入 · 点击取消','Saved · Remove') : tr('+ 加入词库','+ Save'), 'lookup-btn-pill', () => {
      if (savedAt >= 0) {
        const [item] = saved.splice(savedAt,1);
        removeFromQueue(item);
      } else {
        const item = {term, definition, type, example, context:lookup.context, date:day(0)};
        saved.unshift(item);
        queueNewItem(item);
      }
      renderLookup();
      renderLibrary();
      renderReview();
      showLexiToast(savedAt >= 0 ? tr('已移出词库','Removed from library') : tr('已加入词库','Added to library'));
    });
    save.classList.toggle('saved', savedAt >= 0);
    header.append(heading, save);
    resultCard.append(header);
    if (ipa) resultCard.append(element('p', ipa, 'app-muted'));
    resultCard.append(button('◖ ' + t('speech'), 'ctx-link', () => readAloud(type.startsWith('zh_') ? definition : title)));
    resultCard.append(element('h4', t(parts ? 'naturalTranslation' : 'coreMeaning')), element('p', definition));
    if (example) resultCard.append(element('h4', t('example')), element('p', example, 'app-muted'));
    if (parts) {
      const details = element('div', '', 'result-details');
      const toggle = button(t('sentenceSections'), 'result-accordion-toggle', () => fold.setOpen(!fold.open));
      const body = element('div');
      body.id = 'sentenceParts';
      toggle.setAttribute('aria-controls', body.id);
      for (const part of parts.filter(part => part.term)) {
        body.append(button(part.term + ' · ' + part.meaning, 'recent-item', () => runLookup(part.term, term)));
      }
      details.append(toggle, body);
      const fold = accordion(body, toggle);
      resultCard.append(details);
    }
  }

  const home = $('lookupHome');
  const options = $('lookupOptions');
  const menu = $('lookupMenu');
  const suggestions = $('searchSuggestions');
  suggestions.addEventListener('pointerdown', event => event.preventDefault());
  const historySelected = new Set();
  const typoSamples = new Map([['resiliant','resilient'], ['resillient','resilient'], ['argu','argue'], ['shampoe','shampoo']]);
  linked.set('shampoo', {title:'shampoo', definition:'洗发水', ipa:'/ʃæmˈpuː/', example:'I ran out of shampoo.'});
  for (const [term,definition] of [['res','远程输入服务'],['result','结果；成绩'],['research','研究；调查'],['rest','休息；其余'],['response','回应；反应'],['resource','资源；办法']]) {
    linked.set(term,{title:term,definition});
  }
  linked.set('comfortable', {title:'comfortable',definition:'舒适的；自在的',ipa:'/ˈkʌmftəbəl/',example:'This chair is comfortable.'});
  linked.set('come up with', {title:'come up with',definition:'想出；提出',ipa:'/kʌm ʌp wɪð/',example:'Can you come up with an idea?'});

  function setOptions(open) {
    menu.hidden = !open;
    options.setAttribute('aria-expanded', String(open));
  }

  function resetHome() {
    resultStack = [];
    lookup = null;
    $('lookupRecent').hidden = false;
    query.value = '';
    context.value = '';
    home.classList.remove('at-top');
    contextFold.setOpen(false);
    setRecent(false);
    setOptions(false);
    suggestions.hidden = true;
    historyManaging = false;
    historySelected.clear();
    $('historySearchInput').value = '';
    updateContextToggle();
  }

  function setRecent(open) {
    recentFold.setOpen(open);
    home.classList.toggle('at-top', open);
  }

  function renderRecent() {
    const list = $('recentList');
    $('recentCountLabel').textContent = tr(history.length + ' 条', String(history.length));
    const rows = history.slice(0, 7).map(item => {
      const row = button('', 'recent-item', () => runLookup(item.term, item.context));
      const meaning = translations[item.term] || linked.get(item.term)?.definition;
      row.append(element('strong',item.term), element('small',meaning,'app-muted'));
      return row;
    });
    if (!rows.length) rows.push(element('p', tr('暂无查询记录','No recent lookups'), 'app-muted'));
    rows.push(button(t('historyMore'),'ctx-link history-more', () => {
      renderHistory();
      showView('history');
    }));
    list.replaceChildren(...rows);
  }

  function renderSuggestions() {
    const prefix = query.value.trim().toLocaleLowerCase();
    const candidates = [...new Set([...history.map(item => item.term), ...linked.keys()])];
    const selected = !prefix || !/^[a-z]/i.test(prefix) ? [] : candidates
      .filter(term => term.toLocaleLowerCase().startsWith(prefix)).sort((a,b) => Number(b === prefix) - Number(a === prefix)).slice(0, 7);
    suggestions.hidden = !selected.length;
    $('lookupRecent').hidden = Boolean(prefix);
    suggestions.replaceChildren(...selected.map(term => {
      const line = element('div', '', 'suggestion-row');
      const submit = button('', 'suggestion-word', () => runLookup(term));
      submit.append(element('strong', term.slice(0, prefix.length)), term.slice(prefix.length));
      const meaning = linked.get(term)?.definition;
      if (meaning) submit.append(element('small', meaning));
      const fill = button('↖', 'suggestion-fill', () => {
        query.value = term;
        query.focus();
        query.setSelectionRange?.(term.length, term.length);
        renderSuggestions();
      });
      fill.setAttribute('aria-label', tr('填入 ' + term, 'Fill in ' + term));
      line.append(submit, fill);
      return line;
    }));
  }

  function lookupBack() {
    const last = resultStack.pop();
    if (!last || (last.view === 'review' && !reviewEnabled)) {
      resetHome();
      currentTab = 'lookup';
      updateNav();
      showView('lookup', true);
      return;
    }
    lookup = last.lookup;
    if (last.view === 'lookup') {
      query.value = '';
      context.value = '';
      $('lookupRecent').hidden = false;
      home.classList.remove('at-top');
      contextFold.setOpen(false);
      setRecent(false);
      updateContextToggle();
    }
    currentTab = last.view === 'library' || last.view === 'review' ? last.view : 'lookup';
    updateNav();
    linkedSlide?.cancel();
    renderLookup();
    if (last.view === 'history') renderHistory();
    showView(last.view,true);
    $('panel-' + last.view).scrollTop = last.scroll;
  }

  let linkedSlide;
  function runLookup(term = query.value, source = context.value, correction = true) {
    term = term.trim();
    if (!term) { query.focus(); return; }
    const previous = view;
    resultStack.push({view:previous, lookup, scroll:$('panel-' + previous).scrollTop});
    if (resultStack.length > 20) resultStack.shift();
    query.blur();
    setOptions(false);
    currentTab = 'lookup';
    updateNav();

    const corrected = correction && typoSamples.get(term.toLocaleLowerCase());
    const resolved = corrected || term;
    const normal = resolved.toLocaleLowerCase().replace(/[.!?]+$/, '');
    const sentence = Object.keys(lookupSamples).find(key => key.toLocaleLowerCase().replace(/[.!?]+$/, '') === normal);
    const sample = sentence && lookupSamples[sentence];
    const hit = linked.get(normal);
    const type = /\p{Script=Han}/u.test(resolved) ? 'zh_vocab' : resolved.includes(' ') ? 'phrase' : 'word';
    lookup = sample
      ? {term:sentence, title:sentence, definition:translations[sentence], type:'sentence', parts:sample.parts, context:source}
      : hit ? {...hit, term:resolved, type, context:source} : {term:resolved, context:source};
    if (corrected) lookup.original = term;
    if (lookup.title) {
      const existing = history.findIndex(item => item.term === lookup.term && item.context === source);
      if (existing !== -1) history.splice(existing,1);
      history.unshift({term:lookup.term,context:source,date:day(0)});
      if (history.length > 20) history.pop();
      renderRecent();
    }

    renderLookup();
    showView('result');
    const panel = $('panel-result');
    panel.scrollTop = 0;
    linkedSlide?.cancel();
    if (previous === 'result' && !reducedMotion.matches) {
      linkedSlide = panel.animate([{transform:'translateX(16%)',opacity:.65},{transform:'translateX(0)',opacity:1}],slideTiming);
    }
  }


  function updateContextToggle() {
    const open = contextFold.open;
    const toggle = $('toggleCtxBtn');
    toggle.dataset.i18n = open ? 'mockHideCtx' : 'mockAddCtx';
    toggle.textContent = t(toggle.dataset.i18n);
  }
  options.addEventListener('click', () => setOptions(menu.hidden));
  document.addEventListener('pointerdown', event => {
    if (!menu.hidden && !menu.contains(event.target) && !options.contains(event.target)) setOptions(false);
  });
  $('toggleCtxBtn').addEventListener('click', () => {
    setOptions(false);
    const open = !contextFold.open;
    contextFold.setOpen(open);
    updateContextToggle();
    if (open) {
      setRecent(false);
      home.classList.add('at-top');
      context.focus({preventScroll:true});
    }
  });
  $('toggleRecentBtn').addEventListener('click', () => setRecent(!recentFold.open));
  query.addEventListener('focus', () => {
    setRecent(false);
    home.classList.add('at-top');
    renderSuggestions();
  });
  query.addEventListener('input',renderSuggestions);
  $('panel-lookup').addEventListener('focusout', () => {
    requestAnimationFrame(() => {
      if (!suggestions.contains(document.activeElement) && document.activeElement !== query) {
        suggestions.hidden = true;
        $('lookupRecent').hidden = false;
      }
    });
  });
  query.addEventListener('keydown', event => {
    if (event.key === 'Enter' && !event.isComposing) runLookup();
  });
  $('mockLookupBtn').addEventListener('click', () => runLookup());
  $('resultBack').addEventListener('click', lookupBack);
  $('historyBack').addEventListener('click', () => {
    if (historyManaging) setHistoryManage(false);
    else {
      home.classList.remove('at-top');
      setRecent(false);
      showView('lookup',true);
    }
  });

  function renderHistory() {
    const keyword = $('historySearchInput').value.trim().toLocaleLowerCase();
    const visible = history.filter(item => (item.term + ' ' + item.context).toLocaleLowerCase().includes(keyword));
    const list = $('historyItems');
    list.replaceChildren();
    appendDateGroups(list, visible, historyDays, (item) => {
      const entry = button(item.term,'recent-item history-entry', () => {
        if (!historyManaging) {runLookup(item.term,item.context); return;}
        if (historySelected.has(item)) historySelected.delete(item);
        else historySelected.add(item);
        renderHistory();
      });
      if (historyManaging) entry.setAttribute('aria-pressed', String(historySelected.has(item)));
      return entry;
    });
    if (!visible.length) list.append(element('p',tr('没有匹配的记录','No matching lookups'),'app-muted'));
    const actions = $('historyActions');
    actions.hidden = !historyManaging;
    const clear = button(tr('清空全部','Clear all'),'pill-light', () => confirmHistory(history.slice(), clear));
    const remove = button(tr('删除所选 (' + historySelected.size + ')','Delete selected (' + historySelected.size + ')'),'pill-light', () => confirmHistory([...historySelected], remove));
    clear.disabled = !history.length;
    remove.disabled = !historySelected.size;
    actions.replaceChildren(clear, remove);
  }

  function confirmHistory(items, trigger) {
    confirmAction(tr('删除查询记录？','Delete lookups?'), items.length, trigger, () => {
      for (const item of items) history.splice(history.indexOf(item),1);
      historySelected.clear();
      renderRecent();
      renderHistory();
    });
  }

  function setHistoryManage(managing) {
    historyManaging = managing;
    historySelected.clear();
    const control = $('historyManage');
    control.dataset.i18n = managing ? 'done' : 'manage';
    control.textContent = t(control.dataset.i18n);
    renderHistory();
  }
  $('historyManage').addEventListener('click', () => setHistoryManage(!historyManaging));
  $('historySearchInput').addEventListener('input', renderHistory);

  const photoOverlay = $('photoOverlay');
  const photoBackground = [content, nav];
  const detailOverlay = $('detailOverlay');
  const detailSheet = detailOverlay.querySelector('.phone-sheet');
  const detailContent = $('detailContent');
  const detailHandle = $('detailHandle');
  const toggleDetail = $('toggleDetail');
  const closeDetail = $('closeDetail');
  let detailTrigger = null;
  let detailDrag = null;

  function setDetailExpanded(expanded) {
    detailSheet.classList.toggle('expanded', expanded);
    toggleDetail.setAttribute('aria-expanded', String(expanded));
    toggleDetail.setAttribute('aria-label', t(expanded ? 'collapseDetails' : 'expandDetails'));
  }

  function openDetails(title, details, trigger, expandable = false) {
    $('detailTitle').textContent = title;
    detailContent.replaceChildren(...details);
    detailTrigger = trigger;
    detailSheet.classList.toggle('expandable', expandable);
    toggleDetail.hidden = !expandable;
    detailHandle.hidden = !expandable;
    setDetailExpanded(false);
    detailOverlay.hidden = false;
    detailContent.scrollTop = 0;
    photoBackground.forEach(element => { element.inert = true; });
    closeDetail.focus({preventScroll:true});
  }

  function closeDetails() {
    detailOverlay.hidden = true;
    photoBackground.forEach(element => { element.inert = false; });
    detailTrigger?.focus({preventScroll:true});
    detailTrigger = null;
  }

  closeDetail.addEventListener('click', closeDetails);
  toggleDetail.addEventListener('click', () => setDetailExpanded(!detailSheet.classList.contains('expanded')));
  let backdropPressed = false;
  detailOverlay.addEventListener('pointerdown', event => { backdropPressed = event.target === detailOverlay; });
  detailOverlay.addEventListener('click', event => {
    if (backdropPressed && event.target === detailOverlay) closeDetails();
    backdropPressed = false;
  });
  detailOverlay.addEventListener('keydown', event => {
    if (event.key !== 'Tab') return;
    const controls = [...detailSheet.querySelectorAll('button:not([hidden]):not([disabled]), a[href]')];
    const index = event.shiftKey ? 0 : controls.length - 1;
    if (document.activeElement === controls[index]) {
      event.preventDefault();
      controls[event.shiftKey ? controls.length - 1 : 0].focus();
    }
  });

  detailHandle.addEventListener('pointerdown', event => {
    if (event.button !== 0) return;
    event.preventDefault();
    detailDrag = {pointerId:event.pointerId,y:event.clientY,height:detailSheet.offsetHeight,available:detailOverlay.clientHeight};
    detailSheet.classList.add('dragging');
  });
  window.addEventListener('pointermove', event => {
    if (detailDrag?.pointerId !== event.pointerId) return;
    const size = 100 * (detailDrag.height + detailDrag.y - event.clientY) / detailDrag.available;
    detailSheet.style.setProperty('--sheet-height', Math.max(42, Math.min(92, size)) + '%');
  });
  function finishDetailDrag(event) {
    if (detailDrag?.pointerId !== event.pointerId) return;
    const distance = event.clientY - detailDrag.y;
    const expanded = detailSheet.classList.contains('expanded');
    detailDrag = null;
    detailSheet.classList.remove('dragging');
    detailSheet.style.removeProperty('--sheet-height');
    if (event.type !== 'pointerup') return;
    if (distance < -24) setDetailExpanded(true);
    else if (distance > 30 && expanded) setDetailExpanded(false);
    else if (distance > 36) closeDetails();
  }
  window.addEventListener('pointerup', finishDetailDrag);
  window.addEventListener('pointercancel', finishDetailDrag);

  let cropping = false;
  let crop = {x:10, y:34, width:80, height:30};
  const cropFrame = $('cropFrame');
  function paintCrop() {
    for (const [key,value] of Object.entries(crop)) cropFrame.style[key === 'x' ? 'left' : key === 'y' ? 'top' : key] = value + '%';
  }
  function showCrop(active) {
    cropping = active;
    $('photoTitle').dataset.i18n = active ? 'cropTitle' : 'photoLookup';
    $('photoTitle').textContent = t($('photoTitle').dataset.i18n);
    $('photoSources').hidden = active;
    $('cropPreview').hidden = !active;
    $('recognizeBtn').hidden = !active;
    if (active) {
      crop = {x:10,y:34,width:80,height:30};
      paintCrop();
    }
  }
  function closePhoto() {
    if (cropping) {showCrop(false);return;}
    photoOverlay.hidden = true;
    photoBackground.forEach(element => { element.inert = false; });
    options.focus({preventScroll:true});
  }
  $('mockOcrBtn').addEventListener('click', () => {
    setOptions(false);
    showCrop(false);
    photoOverlay.hidden = false;
    photoBackground.forEach(element => { element.inert = true; });
    $('closePhoto').focus();
  });
  $('closePhoto').addEventListener('click', closePhoto);
  for (const id of ['takePhotoBtn', 'galleryBtn']) {
    $(id).addEventListener('click', () => {
      const samples = Object.keys(translations);
      $('cropText').textContent = samples[ocrIndex++ % samples.length];
      showCrop(true);
    });
  }
  let drag = null;
  cropFrame.addEventListener('pointerdown',event => {
    cropFrame.setPointerCapture(event.pointerId);
    drag = {pointer:event.pointerId,clientX:event.clientX,clientY:event.clientY,corner:event.target.dataset.corner || '',...crop};
  });
  cropFrame.addEventListener('pointermove',event => {
    if (drag?.pointer !== event.pointerId) return;
    const bounds = cropFrame.parentElement.getBoundingClientRect();
    const dx = (event.clientX - drag.clientX) / bounds.width * 100;
    const dy = (event.clientY - drag.clientY) / bounds.height * 100;
    const clamp = (n,min,max) => Math.max(min,Math.min(n,max));
    const {x,y,width,height,corner} = drag;
    crop = {x,y,width,height};
    if (!corner) {
      crop.x = clamp(x+dx,0,100-width);
      crop.y = clamp(y+dy,0,100-height);
    } else {
      if (corner.includes('w')) { crop.x=clamp(x+dx,0,x+width-16); crop.width=x+width-crop.x; }
      else crop.width=clamp(width+dx,16,100-x);
      if (corner.includes('n')) { crop.y=clamp(y+dy,0,y+height-12); crop.height=y+height-crop.y; }
      else crop.height=clamp(height+dy,12,100-y);
    }
    paintCrop();
  });
  cropFrame.addEventListener('lostpointercapture',() => {drag=null;});
  $('recognizeBtn').addEventListener('click', () => {
    const line = $('cropText').getBoundingClientRect();
    const frame = cropFrame.getBoundingClientRect();
    if (line.right < frame.left || line.left > frame.right || line.bottom < frame.top || line.top > frame.bottom) {
      showLexiToast(tr('请将选框移到文字上。','Move the frame over the sample text.'));
      return;
    }
    const text = $('cropText').textContent;
    cropping = false;
    closePhoto();
    runLookup(text,context.value);
  });

  const cardWrap = $('demoFlashcardWrap');
  const flashcard = $('demoFlashcard');
  const ratings = screen.querySelector('.fsrs-row');
  const ratingsFold = accordion(ratings);
  ratings.hidden = false;
  const visibleQueue = () => queue.filter(card => saved.some(item => item.term === card.term &&
    (item.context || '') === (card.context || '') && !item.paused)).slice(0, Math.max(0, Number($('limitSlider').value) - reviewed));

  function queueNewItem(item) {
    if (item.paused) return;
    if (queue.some(card => card.term === item.term && (card.context || '') === (item.context || ''))) return;
    const mode = item.type.startsWith('zh_') ? 'express' : 'word';
    queue.push({term:item.term, context:item.context, mode, front:item.term, back:item.definition, note:item.example || ''});
  }

  function removeFromQueue(item) {
    queue = queue.filter(card => card.term !== item.term || (card.context || '') !== (item.context || ''));
  }

  function flip(flipped) {
    flashcard.classList.toggle('flipped', flipped);
    cardWrap.setAttribute('aria-pressed', String(flipped));
    ratingsFold.setOpen(flipped);
    flashcard.querySelector('.card-face').setAttribute('aria-hidden', String(flipped));
    flashcard.querySelector('.card-back').setAttribute('aria-hidden', String(!flipped));
  }

  function renderReview() {
    const due = visibleQueue();
    const card = due[0];
    $('dueCountText').textContent = tr('待复习 ' + due.length, 'Due ' + due.length);
    $('reviewedCount').textContent = tr('今日已复习 ' + reviewed + ' 张', 'Reviewed today: ' + reviewed);
    cardWrap.hidden = !card;
    $('reviewEmpty').hidden = Boolean(card);
    $('reviewEmpty').textContent = tr('当前没有待复习卡片', 'No cards due');
    if (card) {
      $('cardBadge').textContent = (card.mode === 'express' ? t('modeExpress') : tr('认读', 'Recognition')) + ' · ' + (card.repeat ? tr('本轮再学', 'Relearning') : tr('新卡', 'New'));
      $('cardFrontText').textContent = card.front;
      $('cardBackText').textContent = card.back;
      $('cardBackTip').textContent = card.note;
    }
  }

  function toggleCard() { if (visibleQueue().length) flip(!flashcard.classList.contains('flipped')); }
  cardWrap.addEventListener('click', toggleCard);
  cardWrap.addEventListener('keydown', event => {
    if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); toggleCard(); }
  });
  $('toggleQueueBtn').setAttribute('aria-haspopup', 'dialog');
  $('toggleQueueBtn').addEventListener('click', event => {
    const due = visibleQueue();
    const items = due.map(card => button(card.front, 'recent-item', () => {
      queue = [card, ...queue.filter(item => item !== card)];
      closeDetails();
      flip(false);
      renderReview();
    }));
    if (!items.length) items.push(element('p', tr('当前没有待复习卡片', 'No cards due')));
    openDetails(tr('待复习清单', 'Due cards'), items, event.currentTarget, true);
  });
  screen.querySelectorAll('[data-fsrs]').forEach(control => control.addEventListener('click', () => {
    const card = visibleQueue()[0];
    if (!card || !ratingsFold.open) return;
    const rating = control.dataset.fsrs;
    queue = queue.filter(item => item !== card);
    if (rating === 'master') reviewed++;
    else {
      card.repeat = true;
      queue.splice(rating === 'forgot' ? 2 : 5, 0, card);
    }
    flip(false);
    renderReview();
  }));

  const librarySelected = new Set();
  let pausedOnly = false;
  const typeKinds = {word:'word', phrase:'phrase', sentence:'sentence', zh_vocab:'word', zh_idiom:'phrase', zh_sentence:'sentence'};

  function appendDateGroups(container, items, collapsed, render) {
    const groups = new Map();
    for (const item of items) {
      const date = item.date || day(0);
      if (!groups.has(date)) groups.set(date, []);
      groups.get(date).push(item);
    }
    for (const date of [...groups.keys()].sort().reverse()) {
      const entries = groups.get(date);
      const group = element('section', '', 'phone-date-group');
      const header = button(date + ' (' + entries.length + ')', 'date-accordion-toggle', () => {
        const opening = !fold.open;
        fold.setOpen(opening);
        if (opening) collapsed.delete(date);
        else collapsed.add(date);
      });
      const body = element('div');
      body.id = container.id + '-' + date;
      body.append(...entries.map(render));
      header.setAttribute('aria-controls', body.id);
      group.append(header, body);
      const fold = accordion(body, header, !collapsed.has(date));
      container.append(group);
    }
  }

  function confirmAction(title, count, trigger, action) {
    const dismiss = button(tr('取消','Cancel'), 'pill-light', closeDetails);
    const confirm = button(tr('删除','Delete'), 'pill-light danger', () => {
      closeDetails();
      action();
    });
    const actions = element('div', '', 'app-actions');
    actions.append(dismiss, confirm);
    openDetails(title, [element('p',tr('将删除 ' + count + ' 条演示记录。','This removes ' + count + ' demo entries.')),actions],trigger);
  }

  function libraryItems() {
    const keyword = libraryManaging ? '' : $('libSearchInput').value.trim().toLocaleLowerCase();
    return saved.filter(item => {
      if (libraryManaging && pausedOnly && !item.paused) return false;
      if (filter === 'zh' && !item.type.startsWith('zh_') || filter === 'en' && item.type.startsWith('zh_')) return false;
      return (!subtype || typeKinds[item.type] === subtype) &&
        (item.term + ' ' + item.definition + ' ' + t(typeKeys[item.type])).toLocaleLowerCase().includes(keyword);
    });
  }

  function renderLibrary() {
    const items = libraryItems();
    const control = $('libraryManage');
    control.dataset.i18n = libraryManaging ? 'done' : 'manage';
    control.textContent = t(control.dataset.i18n);
    $('toggleAddWordBtn').hidden = libraryManaging;
    $('libraryModeTag').hidden = !libraryManaging;
    $('libraryModeTag').textContent = tr('管理模式','Manage mode');
    $('librarySearchBox').hidden = libraryManaging;
    $('libraryOverview').hidden = !libraryManaging;
    $('libraryOverviewToggle').textContent = tr('词库概览','Library overview');
    $('libraryOverviewText').textContent = tr('共 ' + saved.length + ' 张 · 已暂停 ' + saved.filter(item => item.paused).length + ' 张', saved.length + ' cards · ' + saved.filter(item => item.paused).length + ' paused');
    $('libraryManageSummary').hidden = !libraryManaging;
    $('libraryCount').textContent = tr('已选 ' + librarySelected.size + ' 张 · 共 ' + saved.length + ' 张', librarySelected.size + ' selected · ' + saved.length + ' total');
    $('libraryPausedOnly').textContent = tr('仅看已暂停', 'Paused only') + ' (' + saved.filter(item => item.paused).length + ')';
    $('libraryPausedOnly').classList.toggle('active', pausedOnly);
    $('libraryPausedOnly').setAttribute('aria-pressed', String(pausedOnly));
    const selectAll = $('librarySelectAll');
    const allVisibleSelected = items.length > 0 && items.every(item => librarySelected.has(item));
    selectAll.hidden = !libraryManaging;
    selectAll.disabled = !items.length;
    selectAll.textContent = allVisibleSelected ? tr('取消全选','Deselect all') : tr('全选','Select all');
    library.replaceChildren();
    appendDateGroups(library, items, libraryDays, item => {
      const entry = button('', 'lexi-card lib-card', () => {
        if (libraryManaging) {
          if (librarySelected.has(item)) librarySelected.delete(item);
          else librarySelected.add(item);
          renderLibrary();
          return;
        }
        const lookupAction = button(tr('在查词中打开 ↗', 'Open in lookup ↗'), 'ctx-link', () => {
          closeDetails();
          runLookup(item.term, item.context || '');
        });
        const caption = element('p',t(typeKeys[item.type]) + (item.paused ? tr(' · 已暂停',' · Paused') : ''),'result-tag');
        const sample = linked.get(item.term.toLocaleLowerCase());
        const sections = [caption];
        if (sample?.ipa) sections.push(element('p', sample.ipa, 'detail-phonetics'));
        const meaning = element('div', '', 'detail-section');
        meaning.append(element('h4', t('coreMeaning')), element('p', item.definition));
        sections.push(meaning);
        const example = item.example || sample?.example;
        if (example && example !== item.term) {
          const usage = element('div', '', 'detail-section');
          usage.append(element('h4', t('example')), element('p', example));
          sections.push(usage);
        }
        openDetails(item.term,[...sections,lookupAction],entry,true);
      });
      if (libraryManaging) entry.setAttribute('aria-pressed', String(librarySelected.has(item)));
      else entry.setAttribute('aria-haspopup', 'dialog');
      const label = element('span','','lib-entry-text');
      label.append(element('strong', item.term), element('small', item.definition, 'app-muted'));
      entry.append(element('span','','lib-kind-dot kind-' + typeKinds[item.type]), label);
      if (item.paused) entry.append(element('span',tr('已暂停','Paused'),'pill-light'));
      return entry;
    });
    if (!items.length) library.append(element('p',tr('当前筛选下暂无词句','No cards match these filters'),'app-muted'));
    renderLibraryActions();
  }

  function renderLibraryActions() {
    const bar = $('libraryActions');
    bar.hidden = !libraryManaging;
    const pause = button(tr('暂停复习', 'Pause'), 'pill-light', () => updateCards(true));
    const resume = button(tr('恢复复习', 'Resume'), 'pill-light', () => updateCards(false));
    const remove = button(tr('删除','Delete'), 'pill-light danger', () => {
      const count = librarySelected.size;
      confirmAction(tr('删除选中的卡片？','Delete selected cards?'),count,remove,() => {
        for (const item of librarySelected) {
          saved.splice(saved.indexOf(item),1);
          removeFromQueue(item);
        }
        librarySelected.clear();
        renderLibrary();
        renderReview();
      });
    });
    pause.disabled = ![...librarySelected].some(item => !item.paused);
    resume.disabled = ![...librarySelected].some(item => item.paused);
    remove.disabled = !librarySelected.size;
    bar.replaceChildren(pause, resume, remove);
  }

  function updateCards(pause) {
    for (const item of librarySelected) item.paused = pause;
    librarySelected.clear();
    renderLibrary();
    renderReview();
  }

  function setLibraryManage(managing) {
    libraryManaging = managing;
    librarySelected.clear();
    pausedOnly = false;
    screen.classList.toggle('managing-library', view === 'library' && managing);
    if (view === 'library' && !reducedMotion.matches) {
      $('panel-library').animate([{transform:'translateX(' + (managing ? 100 : -100) + '%)'},{transform:'translateX(0)'}],slideTiming);
    }
    renderLibrary();
  }

  function renderSubtypes() {
    const controls = $('libTypes');
    controls.replaceChildren(...['','word','phrase','sentence'].map(key => {
      const chip = button(key ? t(typeKeys[key]) : tr('全部类型','All types'), 'mode-pill', () => {
        subtype = key;
        renderSubtypes();
        renderLibrary();
      });
      chip.classList.toggle('active', subtype === key);
      chip.setAttribute('aria-pressed', String(subtype === key));
      return chip;
    }));
  }
  $('libraryManage').addEventListener('click', () => setLibraryManage(!libraryManaging));
  $('librarySelectAll').addEventListener('click', () => {
    const items = libraryItems();
    const clear = items.every(item => librarySelected.has(item));
    for (const item of items) {
      if (clear) librarySelected.delete(item);
      else librarySelected.add(item);
    }
    renderLibrary();
  });
  $('libraryPausedOnly').addEventListener('click', () => {
    pausedOnly = !pausedOnly;
    renderLibrary();
  });
  $('toggleAddWordBtn').addEventListener('click', () => {
    switchTab('lookup');
    resultStack.push({view:'library', lookup:null, scroll:0});
  });
  $('libSearchInput').addEventListener('input', () => {
    $('clearLibSearchBtn').style.display = $('libSearchInput').value ? 'inline-block' : 'none';
    renderLibrary();
  });
  $('clearLibSearchBtn').addEventListener('click', () => {
    $('libSearchInput').value = '';
    $('clearLibSearchBtn').style.display = 'none';
    renderLibrary();
  });
  const languageFilters = $('libFilterPills');
  languageFilters.querySelectorAll('[data-filter]').forEach((control, index) => control.addEventListener('click', () => {
    filter = control.dataset.filter;
    selectControl(control, '[data-filter]');
    languageFilters.style.setProperty('--filter-active', index);
    renderLibrary();
  }));

  screen.querySelectorAll('[data-acc]').forEach(control => {
    const card = $(control.dataset.acc);
    const fold = accordion($(control.getAttribute('aria-controls')), control);
    control.addEventListener('click', () => {
      const open = !fold.open;
      fold.setOpen(open);
      card.classList.toggle('open', open);
    });
  });

  function chooseValue(selector, property) {
    screen.querySelectorAll(selector).forEach(control => control.addEventListener('click', () => {
      selectControl(control, selector);
      screen.dataset[property] = control.dataset[property];
    }));
  }
  chooseValue('[data-phone-theme]', 'phoneTheme');
  chooseValue('[data-read-size]', 'readSize');
  chooseValue('[data-ambience]', 'ambience');
  screen.querySelectorAll('[data-app-lang]').forEach(control => control.addEventListener('click', () => setLanguage(control.dataset.appLang)));

  $('fetchModelsBtn').addEventListener('click', () => {
    const model = $('previewModel');
    if (model.options.length === 1) model.add(new Option('deepseek-v4-pro', 'deepseek-v4-pro'));
    model.focus();
  });
  $('testApiBtn').addEventListener('click', () => showLexiToast(t('testHint')));
  const reviewPreference = 'lexi-preview-review';
  const reviewTab = nav.querySelector('[data-tab="review"]');
  $('limitSlider').addEventListener('input', event => {
    $('dailyLimitVal').textContent = event.target.value;
    renderReview();
  });
  const reviewChoices = [...screen.querySelectorAll('[data-review-visible]')];
  function setReviewVisible(enabled) {
    reviewEnabled = enabled;
    selectControl(reviewChoices.find(button => (button.dataset.reviewVisible === 'yes') === enabled), '[data-review-visible]');
    screen.dataset.review = enabled ? 'on' : 'off';
    reviewTab.inert = !enabled;
    reviewTab.setAttribute('aria-hidden', String(!enabled));
    limitFold.setOpen(enabled);
    if (!enabled && currentTab === 'review') switchTab('lookup');
    else updateNav();
  }
  reviewChoices.forEach(control => control.addEventListener('click', () => {
    const enabled = control.dataset.reviewVisible === 'yes';
    setReviewVisible(enabled);
    try { localStorage.setItem(reviewPreference, enabled ? 'on' : 'off'); } catch {}
  }));

  function exportJson() {
    const content = JSON.stringify({app:'Lexi demo', items:saved}, null, 2);
    const url = URL.createObjectURL(new Blob([content], {type:'application/json'}));
    const link = element('a');
    link.href = url;
    link.download = 'lexi-demo-backup.json';
    link.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  }
  $('exportJsonBtn').addEventListener('click', exportJson);
  $('exportPdfBtn').addEventListener('click', () => {
    const documentView = element('section', '', 'print-library');
    documentView.append(element('h1', 'Lexi'));
    for (const item of saved) documentView.append(element('h2', item.term), element('p', item.definition));
    document.body.append(documentView);
    window.print();
    documentView.remove();
  });
  $('importJsonBtn').addEventListener('click', () => $('importFile').click());
  $('importFile').addEventListener('change', async (event) => {
    const file = event.target.files[0];
    event.target.value = '';
    if (!file) return;
    try {
      if (file.size > 100000) throw Error('Large demo file');
      const data = JSON.parse(await file.text());
      if (data.app !== 'Lexi demo' || !Array.isArray(data.items)) throw Error('Invalid demo file');
      const items = data.items.filter(item => item && typeof item.term === 'string' && item.term.trim() &&
        typeof item.definition === 'string' && Object.hasOwn(typeKeys, item.type));
      for (const item of items) {
        if (saved.some(existing => existing.term === item.term)) continue;
        const entry = {term:item.term, definition:item.definition, type:item.type, paused:item.paused === true, date:day(0)};
        saved.push(entry);
        queueNewItem(entry);
      }
      renderLibrary();
      renderReview();
      showLexiToast(tr('已导入演示词库', 'Demo vocabulary imported'));
    } catch {
      showLexiToast(tr('请选择网页演示导出的 JSON。', 'Choose JSON exported from the website demo.'));
    }
  });

  function renderUpdate() {
    const config = {
      idle: ['',t('updateCheck')],
      checking: [tr('正在检查更新…','Checking for updates…'),''],
      ready: [tr('发现示例新版','Sample update found'),tr('下载更新','Download update')],
      downloading: [tr('正在下载更新…','Downloading update…'),''],
      install: [tr('示例更新已下载，可以安装。','The sample update is ready to install.'),tr('安装更新','Install update')],
      done: [tr('已演示打开 Android 安装界面。','Android installer step previewed.'),t('updateCheck')]
    };
    const [status, action] = config[ota];
    $('updateStatus').textContent = status;
    $('updateStatus').hidden = !status;
    $('checkOtaBtn').textContent = action;
    $('checkOtaBtn').hidden = !action;
    $('laterOtaBtn').hidden = ota !== 'ready' && ota !== 'install';
    $('laterOtaBtn').textContent = tr('稍后','Later');
  }
  function setUpdate(value) { ota = value; renderUpdate(); }
  $('checkOtaBtn').addEventListener('click', () => {
    if (ota === 'idle' || ota === 'done') {
      setUpdate('checking');
      setTimeout(() => setUpdate('ready'), 530);
    } else if (ota === 'ready') {
      setUpdate('downloading');
      $('otaBarWrap').classList.add('show');
      requestAnimationFrame(() => { $('otaBarFill').style.width = '100%'; });
      setTimeout(() => {
        $('otaBarWrap').classList.remove('show');
        $('otaBarFill').style.width = '0';
        setUpdate('install');
      }, 680);
    } else if (ota === 'install') setUpdate('done');
  });
  $('laterOtaBtn').addEventListener('click', () => setUpdate('idle'));

  function setLanguage(next) {
    language = next;
    screen.lang = next === 'zh' ? 'zh-CN' : 'en';
    applyLexiCopy(screen, next);
    setDetailExpanded(detailSheet.classList.contains('expanded'));
    selectControl(screen.querySelector('[data-app-lang="' + next + '"]'), '[data-app-lang]');
    renderLookup();
    renderRecent();
    renderReview();
    renderLibrary();
    renderSubtypes();
    if (document.activeElement === query) renderSuggestions();
    renderHistory();
    renderUpdate();
    updateContextToggle();
  }
  function backInPhone() {
    if (!menu.hidden) setOptions(false);
    else if (!photoOverlay.hidden) closePhoto();
    else if (!detailOverlay.hidden) closeDetails();
    else if (view === 'result') lookupBack();
    else if (view === 'history') $('historyBack').click();
    else if (view === 'library' && libraryManaging) setLibraryManage(false);
    else if (view === 'lookup' && resultStack.length) lookupBack();
    else switchTab('lookup');
  }
  screen.addEventListener('keydown',event => {
    if (event.key === 'Escape') { event.stopPropagation(); backInPhone(); }
  });
  let edgeStart;
  screen.addEventListener('pointerdown',event => {
    const bounds = screen.getBoundingClientRect();
    const localX = event.clientX - bounds.left;
    const edge = localX < 16 ? 1 : localX > bounds.width - 16 ? -1 : 0;
    edgeStart = edge && event.pointerType === 'touch' ? {x:event.clientX,y:event.clientY,edge} : null;
  });
  screen.addEventListener('pointerup',event => {
    if (edgeStart && (event.clientX-edgeStart.x)*edgeStart.edge > 42 && Math.abs(event.clientY-edgeStart.y) < 65) backInPhone();
    edgeStart = null;
  });
  for (const page of ['review','library','settings']) {
    const heading = $('panel-' + page).querySelector('.page-h2');
    const title = element('span', heading.textContent);
    title.dataset.i18n = heading.dataset.i18n;
    delete heading.dataset.i18n;
    const icon = nav.querySelector('[data-tab="' + page + '"] svg').cloneNode(true);
    icon.classList.add('page-icon');
    icon.setAttribute('aria-hidden','true');
    heading.replaceChildren(icon,title);
  }
  try { reviewEnabled = localStorage.getItem(reviewPreference) !== 'off'; } catch {}
  setReviewVisible(reviewEnabled);
  switchTab(currentTab, false);
  flip(false);
  setLanguage('zh');
  return {setLanguage};
})();

