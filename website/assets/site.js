function showLexiToast(message) {
  const toast = document.getElementById('toast');
  clearTimeout(toast.hideTimer);
  toast.textContent = message;
  toast.classList.add('show');
  toast.hideTimer = setTimeout(() => toast.classList.remove('show'), 2400);
}

(() => {
  const $ = id => document.getElementById(id);
  let language = 'zh';
  let context = 0;
  const tr = (zh, en) => language === 'zh' ? zh : en;
  const contextControls = [...document.querySelectorAll('#ctxDemoPills .ctx-pill')];

  function setContext(index) {
    context = index;
    const sample = contextSamples[language][index];
    contextControls.forEach((button, position) => {
      button.classList.toggle('lit', index === position);
      button.setAttribute('aria-pressed', String(index === position));
    });
    $('ctxDemoOutput').textContent = sample.out;
    $('ctxDemoNote').textContent = sample.note;
  }

  function setLanguage(next) {
    language = next;
    document.documentElement.lang = tr('zh-CN', 'en');
    document.title = tr('Lexi | 一词一境，温故知新', 'Lexi | AI Dictionary & Flashcards for Android');
    applyLexiCopy(document, next);
    lexiPhone.setLanguage(next);
    $('langToggle').textContent = tr('EN', '中');
    $('langToggle').setAttribute('aria-label', tr('Switch to English', '切换到简体中文'));
    setContext(context);
  }
  $('langToggle').addEventListener('click', () => setLanguage(tr('en', 'zh')));
  contextControls.forEach((control, index) => control.addEventListener('click', () => setContext(index)));

  const stages = [...document.querySelectorAll('.stage-scene')];
  const stageTabs = [...document.querySelectorAll('.stage-tab')];
  function selectScene(index) {
    stageTabs.forEach((button, position) => {
      button.classList.toggle('active', position === index);
      button.setAttribute('aria-pressed', String(position === index));
      button.setAttribute('aria-controls', stages[position].id);
    });
    stages.forEach((scene, position) => scene.classList.toggle('active', position === index));
  }
  stageTabs.forEach((tab, index) => tab.addEventListener('click', () => selectScene(index)));
  selectScene(0);

  const changelog = $('changelogToggle');
  changelog.setAttribute('aria-expanded', 'false');
  changelog.setAttribute('aria-controls', 'changelogContent');
  changelog.addEventListener('click', () => {
    const open = $('changelogContent').classList.toggle('open');
    changelog.setAttribute('aria-expanded', String(open));
    $('changelogArrow').textContent = open ? '▴' : '▾';
  });

  const dialog = $('downloadModal');
  const directApk = $('directApk');
  let trigger = null;
  const background = [...document.querySelectorAll('body > header, body > main, body > footer, .bottom-cta-bar')];

  function openDownload(button) {
    trigger = button;
    background.forEach(element => { element.inert = true; });
    document.body.classList.add('dialog-open');
    dialog.classList.add('open');
    directApk.focus({preventScroll:true});
  }

  function closeDownload() {
    if (!trigger) return;
    dialog.classList.remove('open');
    document.body.classList.remove('dialog-open');
    background.forEach(element => { element.inert = false; });
    trigger.focus({preventScroll:true});
    trigger = null;
  }

  for (const id of ['downloadBtnNav','downloadBtnMain','downloadBtnBottom','downloadBtnBar']) {
    const button = $(id);
    button.setAttribute('aria-haspopup', 'dialog');
    button.setAttribute('aria-controls', dialog.id);
    button.addEventListener('click', () => openDownload(button));
  }
  dialog.addEventListener('click', event => {
    if (event.target === dialog) closeDownload();
  });
  dialog.addEventListener('keydown', event => {
    if (event.key === 'Escape') closeDownload();
    else if (event.key === 'Tab') {
      event.preventDefault();
      directApk.focus({preventScroll:true});
    }
  });

  const pointer = matchMedia('(hover: hover) and (pointer: fine) and (prefers-reduced-motion: no-preference)');
  const phoneStage = $('phoneStage');
  const phoneFrame = $('phoneFloat');
  const ring = $('cursorRing');
  const dot = $('cursorDot');
  const glow = $('mouseGlow');
  let x = -100, y = -100, rx = -100, ry = -100, frame = 0;

  function follow() {
    rx += (x - rx) * .22;
    ry += (y - ry) * .22;
    ring.style.transform = 'translate3d(' + rx + 'px,' + ry + 'px,0) translate(-50%, -50%)';
    frame = Math.abs(x - rx) + Math.abs(y - ry) > .1 ? requestAnimationFrame(follow) : 0;
  }
  document.addEventListener('pointermove', event => {
    if (!pointer.matches || event.pointerType !== 'mouse') return;
    x = event.clientX;
    y = event.clientY;
    document.body.classList.add('site-pointer');
    dot.style.transform = 'translate3d(' + (x - 2.5) + 'px,' + (y - 2.5) + 'px,0)';
    if (!phoneFrame.contains(event.target)) glow.style.transform = 'translate3d(' + (x - 210) + 'px,' + (y - 210) + 'px,0)';
    ring.classList.toggle('hovering', Boolean(event.target.closest('button, a, [role="button"]')));
    if (!frame) frame = requestAnimationFrame(follow);
  });
  document.addEventListener('pointerdown', () => ring.classList.add('clicking'));
  document.addEventListener('pointerup', () => ring.classList.remove('clicking'));
  pointer.addEventListener('change', () => {
    cancelAnimationFrame(frame);
    frame = 0;
    document.body.classList.remove('site-pointer');
    ring.classList.remove('clicking', 'hovering');
    phoneFrame.style.transform = '';
  });
  const phoneScreen = $('deviceScreen');
  let isTilted = false;
  function resetTilt() {
    if (!isTilted) return;
    phoneFrame.style.transform = '';
    isTilted = false;
  }
  phoneStage.addEventListener('pointermove', event => {
    if (!pointer.matches || event.pointerType !== 'mouse') return;
    if (phoneScreen.contains(event.target)) { resetTilt(); return; }
    isTilted = true;
    const rect = phoneStage.getBoundingClientRect();
    const px = (event.clientX - rect.left) / rect.width - .5;
    const py = (event.clientY - rect.top) / rect.height - .5;
    phoneFrame.style.transform = 'rotateY(' + px * 6 + 'deg) rotateX(' + -py * 6 + 'deg)';
  });
  phoneStage.addEventListener('pointerleave', resetTilt);

  setLanguage('zh');
  if ('IntersectionObserver' in window) {
    document.documentElement.classList.add('js');
    const observer = new IntersectionObserver(entries => {
      entries.forEach(entry => {
        if (!entry.isIntersecting) return;
        entry.target.classList.add('visible');
        observer.unobserve(entry.target);
      });
    }, {threshold:.10, rootMargin:'0px 0px -30px 0px'});
    document.querySelectorAll('.reveal').forEach(element => observer.observe(element));
  }
})();

