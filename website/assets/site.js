"use strict";

(() => {
  const language = document.querySelector("#language");
  const parallel = document.querySelector(".parallel");
  const flash = document.querySelector(".deck .flash");
  const dialog = document.querySelector("#download-qr");

  function setLanguage(lang) {
    const t = lexiCopy[lang];
    document.documentElement.lang = lang === "zh" ? "zh-CN" : "en";
    language.lang = lang === "zh" ? "en" : "zh-CN";
    language.querySelector("span").textContent = lang === "zh" ? "EN" : "中文";
    language.setAttribute("aria-label",lang === "zh" ? "English" : "简体中文");
    document.title = t.meta;
    document.querySelector('[property="og:title"]').content = t.meta;
    document.querySelectorAll('[name="description"], [property="og:description"]').forEach(node => node.content = t.description);
    document.querySelectorAll("[data-i18n]").forEach(node => node.textContent = t[node.dataset.i18n]);
    document.querySelectorAll("[data-label]").forEach(node => node.setAttribute("aria-label",t[node.dataset.label]));
    lexiPhone.setLanguage(lang);
  }
  language.onclick = () => setLanguage(language.lang === "en" ? "en" : "zh");
  setLanguage("zh");

  // Animation timelines pause in place, even if the section leaves midway through a line.
  const playback = new IntersectionObserver(([entry]) => {
    parallel.classList.toggle("playing", entry.isIntersecting);
  });
  playback.observe(parallel);

  if (!matchMedia("(prefers-reduced-motion: reduce)").matches) {
    const targets = [...document.querySelectorAll("section:not(.hero) .wrap > *, .pair article")]
      .filter(node => !node.matches(".pair"));
    const reveal = new IntersectionObserver(entries => {
      for (const entry of entries) {
        if (!entry.isIntersecting) continue;
        entry.target.classList.add("arrived");
        reveal.unobserve(entry.target);
      }
    }, {threshold: .01, rootMargin: "0px 0px 60px 0px"});
    const checkVisible = () => {
      for (const node of targets) {
        if (node.classList.contains("arrived")) continue;
        if (node.getBoundingClientRect().top < innerHeight + 60) {
          node.classList.add("arrived");
          reveal.unobserve(node);
        }
      }
    };
    targets.forEach(node => {
      node.classList.add("reveal");
      if (node.getBoundingClientRect().top < innerHeight * 0.95) node.classList.add("arrived");
      else reveal.observe(node);
    });
    addEventListener("hashchange", () => requestAnimationFrame(checkVisible));
  }

  // The same grid transition handles page disclosures and dynamically created phone cards.
  document.addEventListener("click", event => {
    const trigger = event.target.closest(".disclosure");
    if (!trigger) return;
    const panel = document.getElementById(trigger.getAttribute("aria-controls"));
    const expanded = trigger.getAttribute("aria-expanded") === "true";
    trigger.setAttribute("aria-expanded", !expanded);
    panel.inert = expanded;
  });

  const excerpt = document.querySelector(".excerpt");
  const typed = document.querySelector(".typed span");
  function suggest(word) {
    typed.textContent = word || "ser";
    document.querySelector(".typed button").hidden = !word;
    document.querySelectorAll("[data-match]").forEach(node => node.hidden = !!word);
    excerpt.hidden = !word;
    excerpt.textContent = word === "serene" ? "The lake was serene at dawn." : "We met by pure serendipity.";
  }
  document.querySelectorAll("[data-match]").forEach(node => node.onclick = () => suggest(node.dataset.match));
  document.querySelector(".typed button").onclick = () => suggest("");
  flash.onclick = () => flash.setAttribute("aria-pressed",flash.getAttribute("aria-pressed") !== "true");

  document.querySelectorAll('[aria-controls="download-qr"]').forEach(trigger => {
    trigger.onclick = () => dialog.showModal();
  });
  dialog.querySelector("button").onclick = () => dialog.close();
  dialog.onclick = event => {
    const rect = dialog.getBoundingClientRect();
    if (event.clientX < rect.left || event.clientX > rect.right ||
        event.clientY < rect.top || event.clientY > rect.bottom) dialog.close();
  };
})();
