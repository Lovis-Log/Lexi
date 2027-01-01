"use strict";

// The interactive sample only reads these entries. Edits last until the page closes.
const lexiPhone = (() => {
  const entries = [
    ["tacit", "心照不宣", "/ˈtæs.ɪt/", "They had a tacit agreement to leave it at that.", "两人心照不宣，谁也没再提这件事。", "adj.", "understood without being said"],
    ["serendipity", "意外之喜", "/ˌser.ənˈdɪp.ə.ti/", "We met by pure serendipity.", "我们的相遇纯属机缘巧合。", "n.", "a happy accident"],
    ["serene", "宁静的", "/səˈriːn/", "The lake was serene at dawn.", "清晨的湖面很宁静。", "adj.", "calm and peaceful"],
    ["in passing", "顺口提起", "/ɪn ˈpæs.ɪŋ/", "She mentioned it in passing.", "她顺口提了一句。", "phr.", "briefly, as an aside"],
    ["linger", "流连", "/ˈlɪŋ.ɡər/", "We lingered by the shore.", "我们在岸边流连。", "v.", "to stay a little longer"],
    ["glimpse", "一瞥", "/ɡlɪmps/", "I caught a glimpse of the sea.", "我瞥见了大海。", "n.", "a brief look"],
    ["subtle", "微妙的", "/ˈsʌt.əl/", "I heard a subtle change in her voice.", "我听出她的声音有了微妙的变化。", "adj.", "hard to notice"],
    ["resonate", "引起共鸣", "/ˈrez.ə.neɪt/", "Her words resonated with me.", "她的话让我深有共鸣。", "v.", "to touch someone deeply"],
    ["unspoken understanding", "默契", "/ʌnˈspəʊ.kən ˌʌn.dəˈstæn.dɪŋ/", "There was an unspoken understanding between them.", "他们之间自有一份默契。", "phr.", "an agreement without words"],
    ["toggle", "切换", "/ˈtɑː.ɡəl/", "Tap to toggle dark mode.", "轻触即可切换深色模式。", "verb", "to switch between two states"],
    ["We met by chance.", "我们偶然相遇。", "", "", "", "", ""]
  ];
  const phone = document.querySelector("#phone");
  const app = phone.querySelector("#app");
  const dock = phone.querySelector(".dock");
  const tabs = ["history", "review", "search", "library", "settings"];
  const saved = new Map([[4,2],[5,2],[7,1],[3,1],[10,1],[0,0],[9,0]]);
  const history = new Map([[6,1],[5,1],[3,0],[1,0],[0,0],[9,0]]);
  const chinese = new Set([0,4,7]);
  const notes = new Map();
  const selected = new Set();
  const folded = new Set();
  const toggleId = 9, sentenceId = 10;
  let reviewEnabled = false;
  let t, lang, view = "result", current = toggleId, previous = "search";
  let term = "toggle", context = "", showContext = false, editing = false, draft = "";
  let managing = false, finding = false, filter = "all", query = "";
  let queue = [], flipped = false;

  const icon = name => `<svg aria-hidden="true"><use href="#${name}"/></svg>`;
  const button = (action, label = action, content = t[label]) =>
    `<button data-action="${action}" aria-label="${t[label]}">${content}</button>`;
  const pair = id => chinese.has(id) ? [entries[id][1], entries[id][0]] : entries[id].slice(0,2);
  const matches = (id, input) => entries[id].slice(0,2).some(s => s.toLowerCase().includes(input.trim().toLowerCase()));
  const row = id => {
    const [word, meaning] = pair(id);
    const kind = id === sentenceId ? "sentence" : entries[id][5] === "phr." || (id === 0 && chinese.has(id)) ? "phrase" : "word";
    return `<button data-id="${id}" data-kind="${kind}"><b>${word}</b><span>${meaning}</span></button>`;
  };

  function openWord(id) {
    if (view !== "result") previous = view === "photo" ? "search" : view;
    if (id !== sentenceId && (view === "search" || view === "result")) {
      if (term.trim()) {
        if (/[\u3400-\u9fff]/u.test(term)) chinese.add(id);
        else chinese.delete(id);
      }
    } else showContext = false;
    current = id;
    term = pair(id)[0];
    history.delete(id);
    history.set(id, 0);
    editing = false;
    go("result");
  }

  function lookup() {
    const result = view === "result";
    if (result && !phone.querySelector('[data-action="back"]')) app.insertAdjacentHTML("beforebegin",button("back","back",icon("back")+t.back));
    app.innerHTML = `${result ? "" : '<div class="wordmark">Lexi</div>'}
      <div class="field">
        ${button("submit","search",icon("search"))}
        <input aria-label="${t.search}" maxlength="64" autocomplete="off" spellcheck="false" enterkeyhint="search">
        ${button("clear","clear",icon("close"))}${button("options","more",icon("more"))}
      </div>
      <div class="options glass" hidden>
        ${button("context",showContext ? "hideContext" : "context")}${button("photo")}
      </div>
      <textarea class="context glass" maxlength="180" aria-label="${t.context}" hidden></textarea>
      <div class="suggestions glass" hidden></div>
      <div class="content"></div>`;
    const field = app.querySelector("input");
    const list = app.querySelector(".suggestions");
    const content = app.querySelector(".content");
    const extra = app.querySelector(".context");
    const clear = app.querySelector('[data-action="clear"]');
    extra.value = context;
    extra.hidden = !showContext;
    extra.oninput = () => { context = extra.value; };
    field.value = term;
    clear.hidden = !term;
    function suggest() {
      term = field.value;
      clear.hidden = !term;
      app.querySelector(".options").hidden = true;
      app.classList.add("typing");
      const ids = entries.map((_,i) => i).filter(i => matches(i,term));
      list.hidden = false;
      content.hidden = true;
      list.innerHTML = (ids.length && term ? "" : `<small>${t.examples}</small>`) +
        (ids.length ? ids : [0,1,2]).slice(0,5).map(row).join("");
      list.dataset.first = ids[0] ?? "";
    }
    field.oninput = field.onfocus = suggest;
    field.onkeydown = e => {
      if (e.key === "Enter" && !e.isComposing) actions.submit();
      if (e.key === "Escape") go("search");
    };
    if (result) showResult(content);
    else if (history.size) content.innerHTML = `<div class="recent glass">
      <button class="disclosure" aria-expanded="false" aria-controls="recents">${t.recent}${icon("more")}</button>
      <div class="panel" id="recents" inert><div>${[...history.keys()].reverse().map(row).join("")}</div></div></div>`;
  }

  const tag = (value, tone = "") => `<span class="tag ${tone}">${value}</span>`;
  const inset = (label, body, tone = "") =>
    `<div class="inset ${tone}"><h3>${label}</h3>${body}</div>`;
  const ipaPair = (us, uk = us) => `<div class="phonetics">
    <span>${t.us} <i>${us}</i></span><span>${t.uk} <i>${uk}</i></span></div>`;
  const example = (en, zh) => `<p class="example">${en}<span>${zh}</span></p>`;

  function analysis() {
    return [
      ["collocations", "toggle a setting · 切换设置<br>toggle between tabs · 在标签页间切换"],
      ["synonyms", t.compare], ["roots", t.origin], ["pitfalls", t.warning]
    ].map(([key, body]) => `<div class="analysis glass">
      <button class="disclosure" aria-expanded="false" aria-controls="explain-${key}">${t[key]}${icon("more")}</button>
      <div class="panel" id="explain-${key}" inert><div><p>${body}</p></div></div>
    </div>`).join("");
  }

  function showResult(content) {
    const [word,zh,ipa,enText,zhText,pos,gloss] = entries[current];
    const isChinese = chinese.has(current);
    const isToggle = current === toggleId && !isChinese;
    const starred = saved.has(current);
    let badges = "", syllables = "", body;
    if (isChinese) {
      badges = current === 0 ? tag(t.idiom,"pos") : "";
      body = inset(t.recommended, `<b>${word}</b>${ipaPair(ipa)}${tag(pos)}
        <p>${current === 0 ? t.silent : gloss}</p>${example(enText,zhText)}`,"candidate");
      if (current === 0) body += `<div class="inset candidate"><b>${entries[8][0]}</b>
        <p>${t.mutual}</p>${example(entries[8][3],entries[8][4])}</div>`;
    } else if (current === sentenceId) {
      body = inset(t.translation,zh,"summary") + inset(t.structure,t.breakdown);
    } else {
      badges = tag(pos,"pos");
      if (isToggle) badges += tag("noun","pos") + tag(t.common,"frequency") + tag("B2");
      if (isToggle || current === 0) syllables = `<small>${isToggle ? "tog·gle" : "tac·it"}</small>`;
      body = ipaPair(ipa, isToggle ? "/ˈtɒɡ.əl/" : ipa);
      body += inset(t.meanings, isToggle ?
        `<p>${tag("v.")} 在两种状态间切换</p><p>${tag("n.")} 拨动开关，切换按钮</p>` :
        `<p>${tag(pos)} ${zh}</p>`, "summary");
      if (isToggle) {
        body += inset(t.grammar,"toggle (between A and B)<br>toggle A on/off");
        body += inset(t.image,t.switch,"imagery");
      }
      body += `<div class="senses"><h3>${t.senses}</h3><ol>
        <li>${tag(pos)}<b>${gloss}</b>${zh}${example(enText,zhText)}</li>
        ${isToggle ? `<li>${tag("noun")}<b>a control with two possible settings</b>切换按钮
          ${example("The toggle is next to the volume slider.","切换按钮就在音量滑块旁边。")}</li>` : ""}
      </ol></div>`;
    }
    content.innerHTML = `<article class="sheet glass">
      ${badges ? `<div class="tags">${badges}</div>` : ""}
      <div class="entry"><div><b>${pair(current)[0]}</b>${syllables}</div>
        ${button("bookmark",starred ? "unstar" : "star",icon("star"))}</div>
      ${body}
    </article>${isToggle ? analysis() : ""}<div class="notes glass"></div>`;
    content.querySelector('[data-action="bookmark"]').setAttribute("aria-pressed",starred);
    renderNote();
  }

  function renderNote() {
    const container = app.querySelector(".notes");
    container.innerHTML = editing ?
      `<textarea maxlength="180" aria-label="${t.note}"></textarea>${button("save")}` :
      button("edit","note",icon("note")+"<span></span>");
    if (editing) {
      const editor = container.querySelector("textarea");
      editor.value = draft;
      editor.oninput = () => { draft = editor.value; };
      editor.focus({preventScroll:true});
      app.scrollTop = app.scrollHeight;
    } else container.querySelector("span").textContent = notes.get(current) || t.note;
  }

  function dateTitle(day) {
    const date = new Date();
    date.setDate(date.getDate()-day);
    const stamp = date.toLocaleDateString(lang === "zh" ? "zh-CN" : "en-US", {month:"short", day:"numeric"});
    return day > 1 ? stamp : (day ? t.yesterday : t.today) + " · " + stamp;
  }

  function collection() {
    const library = view === "library";
    const filters = ["all","english","chinese"].map(key =>
      `<button data-filter="${key}" aria-pressed="${filter === key}">${t[key]}</button>`).join("");
    app.innerHTML = `<div class="app-title">${t[view]}<div class="tools">
      ${button("find","find"+view,icon("search"))}
      ${button("manage")}
      ${library ? button("fold","collapse",icon("fold")) : ""}
    </div></div>
    ${library ? '<div class="segmented">'+filters+'</div>' : ""}
    <div class="finder"><div><input type="search" aria-label="${t["find"+view]}" autocomplete="off"></div></div>
    <div class="list"></div>
    <div class="batch glass" hidden>${button("select")}<span aria-live="polite"></span>${button("remove","remove",icon("trash"))}</div>`;
    const input = app.querySelector("input");
    input.value = query;
    input.oninput = () => { query = input.value; updateList(); };
    app.querySelector(".finder").classList.toggle("open",finding);
    input.disabled = !finding;
    app.querySelector('[data-action="find"]').setAttribute("aria-expanded",finding);
    updateList();
  }

  function updateList() {
    const items = view === "library" ? saved : history;
    const byDay = new Map();
    for (const [id,day] of [...items].reverse()) {
      if (!matches(id,query) || (filter !== "all" && (filter === "chinese") !== chinese.has(id))) continue;
      if (!byDay.has(day)) byDay.set(day,[]);
      byDay.get(day).push(id);
    }
    const list = app.querySelector(".list");
    if (view === "history") {
      const rows = [...byDay.values()].flat();
      list.innerHTML = rows.length ? '<div class="group"><div class="glass">'+rows.map(row).join("")+'</div></div>' : t.none;
    } else list.innerHTML = [...byDay].map(([day,ids]) =>
      `<button class="date" data-day="${day}">${dateTitle(day)} · ${ids.length} ${ids.length === 1 ? t.oneEntry : t.entries}${icon("down")}</button>
       <div class="group"><div class="glass">${ids.map(row).join("")}</div></div>`).join("") || t.none;
    updateFolds();
    updateSelection();
  }

  function updateFolds() {
    const dates = [...app.querySelectorAll("[data-day]")];
    for (const date of dates) {
      const closed = folded.has(date.dataset.day);
      date.setAttribute("aria-expanded",!closed);
      date.nextElementSibling.inert = closed;
    }
    const toggle = app.querySelector('[data-action="fold"]');
    if (!toggle) return;
    const closed = dates.length && dates.every(date => folded.has(date.dataset.day));
    toggle.disabled = !dates.length;
    toggle.setAttribute("aria-label",closed ? t.expand : t.collapse);
    toggle.innerHTML = icon(closed ? "expand" : "fold");
  }

  // Keep the scroll container and all rows mounted while selecting or holding.
  function updateSelection() {
    app.classList.toggle("managing",managing);
    app.querySelector(".batch").hidden = !managing;
    const manage = app.querySelector('[data-action="manage"]');
    manage.textContent = managing ? t.done : t.manage;
    manage.setAttribute("aria-label",manage.textContent);
    let all = true;
    for (const item of app.querySelectorAll("[data-id]")) {
      const active = selected.has(+item.dataset.id);
      if (!active) all = false;
      if (managing) item.setAttribute("aria-pressed",active);
      else item.removeAttribute("aria-pressed");
    }
    const choose = app.querySelector('[data-action="select"]');
    choose.disabled = !app.querySelector("[data-id]");
    choose.textContent = all && !choose.disabled ? t.deselect : t.select;
    choose.setAttribute("aria-label",choose.textContent);
    const remove = app.querySelector('[data-action="remove"]');
    remove.disabled = !selected.size;
    app.querySelector(".batch span").textContent = lang === "zh" ? `${t.chosen} ${selected.size}` : `${selected.size} ${t.chosen}`;
    remove.setAttribute("aria-label",t.remove+" ("+selected.size+")");
  }

  function review() {
    app.innerHTML = `<div class="app-title">${t.review}<small>${saved.size-queue.length} / ${saved.size}</small></div>`;
    if (!queue.length) {
      app.innerHTML += saved.size ? `<p>${t.finished}</p>${button("again")}` : t.none;
      return;
    }
    const [word, meaning] = pair(queue[0]);
    app.innerHTML += `<button class="flash" data-action="turn" aria-pressed="${flipped}">
      <span class="face"><b>${word}</b><small>${t.turn}</small></span>
      <span class="face reverse"><b>${meaning}</b><small>${entries[queue[0]][3]}</small></span>
    </button>
    <div class="ratings" ${flipped ? "" : "hidden"}>${["forgot","unsure","got"].map(key => button(key)).join("")}</div>`;
  }

  function rate(known) {
    const id = queue.shift();
    if (!known) queue.push(id);
    flipped = false;
    review();
  }

  function settings() {
    const dark = phone.classList.contains("dark");
    app.innerHTML = `<div class="app-title">${t.settings}</div>
      <div class="sheet glass">${t.appearance}
        <div class="segmented"><button data-action="light" aria-pressed="${!dark}">${t.light}</button>
          <button data-action="dark" aria-pressed="${dark}">${t.dark}</button></div>
        <button class="switch" data-action="reviewSwitch" role="switch" aria-checked="${reviewEnabled}">${t.reviewSwitch}</button>
        <small>Lexi v0.3.2</small>
      </div>`;
  }

  function theme(value) {
    phone.classList.toggle("dark",value === "dark");
    document.querySelectorAll("[data-theme]").forEach(node => node.setAttribute("aria-pressed",node.dataset.theme === value));
    if (view === "settings") app.querySelectorAll(".segmented button").forEach(node =>
      node.setAttribute("aria-pressed",node.dataset.action === value));
  }

  function photo() {
    app.innerHTML = `<div class="app-title">${t.photo}${button("search","close",icon("close"))}</div>
      <button data-id="1" class="photo-text glass">We met by pure <mark>serendipity</mark>.</button><p>${t.sample}</p>`;
  }

  const screens = {search:lookup, result:lookup, library:collection, history:collection, settings, review, photo};
  function go(next) {
    if (next !== view) {
      managing = finding = false;
      selected.clear();
      folded.clear();
      filter = "all";
      query = "";
    }
    if (next === "review") {
      queue = [...saved.keys()].reverse();
      flipped = false;
    }
    if (next === "search") {
      term = context = "";
      showContext = false;
    }
    view = next;
    render();
  }

  function renderDock() {
    const visible = reviewEnabled ? tabs : ["library","search","settings"];
    dock.classList.toggle("short",!reviewEnabled);
    dock.innerHTML = visible.map(name => button(name,name,name === "search" ?
      `<span class="orb">${icon(name)}</span>` : icon(name)+t[name])).join("");
    selectTab();
  }

  function selectTab() {
    const tab = tabs.includes(view) ? view : "search";
    dock.dataset.tab = tab;
    dock.querySelectorAll("button").forEach(node => node.setAttribute("aria-pressed",node.dataset.action === tab));
  }

  function render() {
    cancelHold();
    phone.querySelector('[data-action="back"]')?.remove();
    selectTab();
    document.querySelectorAll("[data-scene]").forEach(node =>
      node.setAttribute("aria-pressed",node.dataset.scene === view && node.dataset.word === pair(current)[0]));
    app.className = view;
    screens[view]();
    app.scrollTop = 0;
  }

  const actions = {
    reviewSwitch() {
      reviewEnabled = !reviewEnabled;
      app.querySelector(".switch").setAttribute("aria-checked",reviewEnabled);
      renderDock();
    },
    back: () => go(previous),
    clear() {
      const field = app.querySelector("input");
      field.value = "";
      field.focus();
      field.oninput();
    },
    submit() {
      const first = app.querySelector(".suggestions").dataset.first;
      if (term.trim() && first !== undefined && first !== "") openWord(+first);
      else app.querySelector("input").focus();
    },
    options() {
      app.querySelector(".suggestions").hidden = true;
      app.querySelector(".content").hidden = false;
      app.classList.add("typing");
      const menu = app.querySelector(".options");
      menu.hidden = !menu.hidden;
    },
    context() {
      showContext = !showContext;
      lookup();
      app.classList.add("typing");
      if (showContext) app.querySelector(".context").focus();
    },
    photo: () => go("photo"),
    bookmark() {
      if (saved.has(current)) saved.delete(current);
      else saved.set(current,0);
      const star = app.querySelector('[data-action="bookmark"]');
      star.setAttribute("aria-pressed",saved.has(current));
      star.setAttribute("aria-label",saved.has(current) ? t.unstar : t.star);
    },
    edit() {
      draft = notes.get(current) || "";
      editing = true;
      renderNote();
    },
    save() {
      notes.set(current,draft.trim());
      if (draft.trim() && !saved.has(current)) saved.set(current,0);
      editing = false;
      renderNote();
      const star = app.querySelector('[data-action="bookmark"]');
      star.setAttribute("aria-pressed",saved.has(current));
      star.setAttribute("aria-label",saved.has(current) ? t.unstar : t.star);
      app.querySelector('[data-action="edit"]').focus({preventScroll:true});
    },
    find() {
      finding = !finding;
      app.querySelector(".finder").classList.toggle("open",finding);
      app.querySelector('[data-action="find"]').setAttribute("aria-expanded",finding);
      const input = app.querySelector("input");
      input.disabled = !finding;
      if (finding) input.focus();
      else {
        input.value = query = "";
        updateList();
      }
    },
    manage() {
      managing = !managing;
      selected.clear();
      updateSelection();
    },
    select() {
      const ids = [...app.querySelectorAll("[data-id]")].map(item => +item.dataset.id);
      const all = ids.every(id => selected.has(id));
      ids.forEach(id => all ? selected.delete(id) : selected.add(id));
      updateSelection();
    },
    remove() {
      const items = view === "library" ? saved : history;
      selected.forEach(id => items.delete(id));
      actions.manage();
      updateList();
    },
    fold() {
      const days = [...app.querySelectorAll("[data-day]")].map(node => node.dataset.day);
      if (days.every(day => folded.has(day))) folded.clear();
      else days.forEach(day => folded.add(day));
      updateFolds();
    },
    turn() {
      flipped = !flipped;
      app.querySelector(".flash").setAttribute("aria-pressed",flipped);
      app.querySelector(".ratings").hidden = !flipped;
    },
    forgot: () => rate(false), unsure: () => rate(false), got: () => rate(true),
    again: () => go("review"),
    light: () => theme("light"), dark: () => theme("dark")
  };

  function toggleItem(id) {
    if (selected.has(id)) selected.delete(id);
    else selected.add(id);
    updateSelection();
  }

  let timer, origin, held;
  function cancelHold() { clearTimeout(timer); origin = null; }
  app.addEventListener("pointerdown", e => {
    held = null;
    const item = e.target.closest(".group button");
    if (!item || e.button !== 0 || !e.isPrimary) return;
    origin = [e.clientX,e.clientY];
    timer = setTimeout(() => {
      held = item;
      managing = true;
      toggleItem(+item.dataset.id);
    }, 480);
  });
  app.addEventListener("pointermove", e => {
    if (origin && Math.hypot(e.clientX-origin[0],e.clientY-origin[1]) > 8) cancelHold();
  });
  for (const name of ["pointerup","pointercancel","pointerleave"]) app.addEventListener(name,cancelHold);
  app.addEventListener("contextmenu", e => { if (e.target.closest(".group")) e.preventDefault(); });

  phone.addEventListener("click", e => {
    const target = e.target.closest("button");
    if (!target || (target === held && e.detail)) return;
    const {action,id,day,filter: choice} = target.dataset;
    if (tabs.includes(action)) go(action);
    else if (action) actions[action]();
    else if (choice) {
      filter = choice;
      selected.clear();
      folded.clear();
      app.querySelectorAll("[data-filter]").forEach(node => node.setAttribute("aria-pressed",node === target));
      app.querySelector(".list").scrollTop = 0;
      updateList();
    } else if (day !== undefined) {
      if (folded.has(day)) folded.delete(day);
      else folded.add(day);
      updateFolds();
    } else if (id !== undefined) {
      if (managing) toggleItem(+id);
      else openWord(+id);
    }
  });

  document.querySelectorAll("[data-theme]").forEach(node => node.onclick = () => theme(node.dataset.theme));
  document.querySelectorAll("[data-scene]").forEach(node => node.onclick = () => {
    term = node.dataset.word;
    const id = term === "toggle" ? toggleId : 0;
    if (id === toggleId) chinese.delete(id);
    else chinese.add(id);
    context = "";
    showContext = false;
    openWord(id);
    previous = "search";
  });

  return {
    setLanguage(language) {
      lang = language;
      t = lexiCopy[lang];
      renderDock();
      render();
    }
  };
})();
