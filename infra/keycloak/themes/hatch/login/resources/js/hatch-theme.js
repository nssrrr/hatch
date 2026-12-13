// Light or dark, as picked in Hatch: the app keeps the choice in the hatch-theme cookie (ThemeService in the frontend).
// Without one, follow the device, as the app does. Runs in <head>, so the page never shows the wrong theme first.
(function () {
  var picked = document.cookie.match(/(?:^|; )hatch-theme=(light|dark)(?:;|$)/);
  var dark = picked ? picked[1] === 'dark' : window.matchMedia('(prefers-color-scheme: dark)').matches;
  document.documentElement.classList.toggle('pf-v5-theme-dark', dark);
  document.documentElement.style.colorScheme = dark ? 'dark' : 'light';
})();
