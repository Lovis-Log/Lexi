"use strict";

(() => {
  const language = document.querySelector("#language");
  const replay = document.querySelector(".replay");
  const parallel = document.querySelector(".parallel");
  const flash = document.querySelector(".deck .flash");
  const dialog = document.querySelector("dialog");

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

  // Reveal both answers at overlapping intervals without reflowing their text.
  function play() {
    if (matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    parallel.querySelectorAll("article").forEach((card,i) => {
      card.querySelectorAll("div,p").forEach((line,j) => {
        line.getAnimations().forEach(animation => animation.cancel());
        line.animate([{clipPath:"inset(0 100% 0 0)"},{clipPath:"inset(0 0% 0 0)"}],
          {delay:i*480+j*610, duration:j ? 1250 : 700, fill:"backwards", easing:"ease-out"});
      });
    });
  }
  if (matchMedia("(prefers-reduced-motion: reduce)").matches) replay.hidden = true;
  replay.onclick = play;
  const observer = new IntersectionObserver(entries => {
    if (entries.some(entry => entry.isIntersecting)) {
      play();
      observer.disconnect();
    }
  },{threshold:.55});
  observer.observe(parallel);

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

  document.querySelector("#scan").onclick = () => dialog.showModal();
  dialog.querySelector("button").onclick = () => dialog.close();
  dialog.onclick = event => {
    const rect = dialog.getBoundingClientRect();
    if (event.clientX < rect.left || event.clientX > rect.right ||
        event.clientY < rect.top || event.clientY > rect.bottom) dialog.close();
  };
})();
