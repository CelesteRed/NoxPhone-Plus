/*
 * The TikTok app's interface. Runs inside tiktok.com in the browser behind the phone's TikTok app (see TikTokApp).
 *
 * TikTok's own page keeps doing the work underneath: signing in, choosing and playing videos, likes,
 * comments. This script lays the page out like the phone app and draws the controls; every control
 * presses TikTok's own button or link. TikTok's sign-in, captcha, age and cookie prompts are never
 * hidden or answered here: they stay on top of everything, and work as TikTok made them.
 *
 * It sends nothing anywhere and never reads what is typed. Text from TikTok is only ever set as
 * text, never as HTML.
 */
(function () {
  'use strict';
  if (window.top !== window || window.__np) return;
  if (location.protocol !== 'https:' || !/(^|\.)tiktok\.com$/.test(location.hostname)) return;

  const ARTICLE = 'article[data-e2e="recommend-list-item-container"]';
  const $ = (s, r) => (r || document).querySelector(s);
  const $$ = (s, r) => Array.from((r || document).querySelectorAll(s));
  const e2e = (n, r) => $('[data-e2e="' + n + '"]', r);
  const PLAYS = !!document.createElement('video').canPlayType('video/mp4; codecs="avc1.64001F, mp4a.40.2"');
  const guard = f => function () { try { return f.apply(this, arguments); } catch (e) { return undefined; } };

  // ---------- small DOM helpers ----------

  function el(tag, cls, ...kids) {
    const n = document.createElement(tag);
    if (cls) n.className = cls;
    for (const k of kids) if (k != null) n.append(k);
    return n;
  }

  const NS = 'http://www.w3.org/2000/svg';
  const ICONS = {
    heart: ['M12 21.2S2 15.3 2 8.7C2 5.5 4.5 3 7.5 3c1.8 0 3.5.9 4.5 2.4C13 3.9 14.7 3 16.5 3 19.5 3 22 5.5 22 8.7c0 6.6-10 12.5-10 12.5z'],
    comment: ['M12 2.8C6.3 2.8 1.8 6.5 1.8 11.2c0 2.7 1.5 5.1 3.9 6.6v3.7l4-2.1c.7.1 1.5.2 2.3.2 5.7 0 10.2-3.7 10.2-8.4S17.7 2.8 12 2.8zM7.5 12.7a1.5 1.5 0 1 1 0-3 1.5 1.5 0 0 1 0 3zm4.5 0a1.5 1.5 0 1 1 0-3 1.5 1.5 0 0 1 0 3zm4.5 0a1.5 1.5 0 1 1 0-3 1.5 1.5 0 0 1 0 3z'],
    save: ['M6 2.8h12c.8 0 1.5.7 1.5 1.5v16.2c0 .8-.9 1.3-1.6.8L12 17.2l-5.9 4.1c-.7.5-1.6 0-1.6-.8V4.3c0-.8.7-1.5 1.5-1.5z'],
    share: ['M13.3 4.6c0-.9 1-1.3 1.7-.7l7 6.6c.5.5.5 1.2 0 1.7l-7 6.6c-.7.6-1.7.2-1.7-.7v-3.3c-4.8-.1-8.1 1.2-10.5 4.2-.4.5-1.1.2-1-.4C2.5 12.6 6.4 8.6 13.3 8z'],
    note: ['M9.5 4.7 20 2.5v13.2a3.3 3.3 0 1 1-2-3V6.9l-6.5 1.4v9.4a3.3 3.3 0 1 1-2-3z'],
    home: ['M11 2.7 2.8 9.6c-.5.4-.8 1-.8 1.7V20c0 .8.7 1.5 1.5 1.5h5.7v-6h5.6v6h5.7c.8 0 1.5-.7 1.5-1.5v-8.7c0-.7-.3-1.3-.8-1.7L13 2.7a1.6 1.6 0 0 0-2 0z'],
    friends: ['M8.5 11.5a4.5 4.5 0 1 0 0-9 4.5 4.5 0 0 0 0 9zM1 20.3c0-4 3.3-6.8 7.5-6.8s7.5 2.8 7.5 6.8c0 .7-.5 1.2-1.2 1.2H2.2c-.7 0-1.2-.5-1.2-1.2zM16.5 11.5a3.7 3.7 0 1 0-1.7-7 6.5 6.5 0 0 1-.6 6.2c.6.5 1.4.8 2.3.8zM17 13.5c-.6 0-1.1 0-1.6.2a8.4 8.4 0 0 1 2.8 6.8H22c.6 0 1-.4 1-1 0-3.5-2.7-6-6-6z'],
    discover: ['M12 1.8a10.2 10.2 0 1 0 0 20.4 10.2 10.2 0 0 0 0-20.4zm4.9 5.9-2.7 6a1 1 0 0 1-.5.5l-6 2.7c-.5.2-.9-.2-.7-.7l2.7-6a1 1 0 0 1 .5-.5l6-2.7c.5-.2.9.2.7.7z'],
    person: ['M12 11.8a4.9 4.9 0 1 0 0-9.8 4.9 4.9 0 0 0 0 9.8zM3 20.7c0-4.3 4-7.2 9-7.2s9 2.9 9 7.2c0 .7-.6 1.3-1.3 1.3H4.3c-.7 0-1.3-.6-1.3-1.3z'],
    play: ['M6 3.8c0-1.2 1.3-1.9 2.3-1.3l13 8.2c1 .6 1 2 0 2.6l-13 8.2c-1 .6-2.3-.1-2.3-1.3z'],
    verified: ['M12 1.5a10.5 10.5 0 1 0 0 21 10.5 10.5 0 0 0 0-21zm5.5 8-6.3 6.4a1.2 1.2 0 0 1-1.7 0l-3-3a1.2 1.2 0 1 1 1.7-1.7l2.1 2.2 5.5-5.6a1.2 1.2 0 0 1 1.7 1.7z'],
    lock: ['M7 10V7.5a5 5 0 0 1 10 0V10h.5c.8 0 1.5.7 1.5 1.5v8c0 .8-.7 1.5-1.5 1.5h-11c-.8 0-1.5-.7-1.5-1.5v-8c0-.8.7-1.5 1.5-1.5zm2 0h6V7.5a3 3 0 0 0-6 0z']
  };
  const LINES = {
    search: 'M10.5 17.5a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM15.7 15.7 21 21',
    back: 'M15 4l-8 8 8 8',
    close: 'M5 5l14 14M19 5 5 19',
    plus: 'M12 5v14M5 12h14',
    check: 'M5 12.5l4.5 4.5L19 7.5',
    menu: 'M4 6.5h16M4 12h16M4 17.5h16',
    link: 'M10 14a4.5 4.5 0 0 0 6.5.3l3-3a4.5 4.5 0 0 0-6.4-6.4L11.5 6.5M14 10a4.5 4.5 0 0 0-6.5-.3l-3 3a4.5 4.5 0 0 0 6.4 6.4l1.6-1.6'
  };

  function icon(name, cls) {
    const s = document.createElementNS(NS, 'svg');
    s.setAttribute('viewBox', '0 0 24 24');
    s.setAttribute('class', 'np-i ' + (cls || ''));
    const p = document.createElementNS(NS, 'path');
    if (LINES[name]) {
      p.setAttribute('d', LINES[name]);
      p.setAttribute('fill', 'none');
      p.setAttribute('stroke', 'currentColor');
      p.setAttribute('stroke-width', '2.2');
      p.setAttribute('stroke-linecap', 'round');
      p.setAttribute('stroke-linejoin', 'round');
    } else {
      p.setAttribute('d', ICONS[name][0]);
      p.setAttribute('fill', 'currentColor');
      p.setAttribute('fill-rule', 'evenodd');
    }
    s.append(p);
    return s;
  }

  // ---------- look ----------

  const CSS = `
  :root{--np-bg:#fff;--np-fg:#161823;--np-soft:#f1f1f2;--np-line:rgba(22,24,35,.12);--np-top:54px;--np-safe:42px;--np-nav:98px;--np-pink:#fe2c55;--np-cyan:#25f4ee}
  :root.np-dark{--np-bg:#121212;--np-fg:#f0f0f0;--np-soft:#2c2c2c;--np-line:rgba(255,255,255,.14)}
  html.np,html.np body{overscroll-behavior:none!important}
  html.np ::-webkit-scrollbar{width:0!important;height:0!important;display:none!important}
  html.np img,html.np a{-webkit-user-drag:none}
  html.np body :not(input):not(textarea):not([contenteditable]):not([contenteditable] *){-webkit-user-select:none;user-select:none}
  html.np .np-side{display:none!important}
  tiktok-cookie-banner{position:relative;z-index:3500}

  #np-ui{position:fixed;inset:0;z-index:1500;pointer-events:none;color:#fff;
    font-family:TikTokFont,"TikTok Sans",Arial,"Noto Sans",sans-serif;font-size:20px;line-height:1.3}
  #np-ui>*{pointer-events:auto}
  #np-ui [hidden]{display:none!important}
  .np-i{display:block;width:1em;height:1em}

  /* feed */
  html.np-feed,html.np-feed body{background:#000!important;overflow:hidden!important}
  html.np-feed #column-list-container{position:fixed!important;left:0!important;right:0!important;top:0!important;bottom:auto!important;
    width:100vw!important;max-width:none!important;height:calc(100vh - var(--np-nav))!important;max-height:none!important;
    margin:0!important;padding:0!important;gap:0!important;z-index:1000!important;overflow:hidden!important;
    scroll-snap-type:none!important;scroll-behavior:auto!important;background:#000!important}
  html.np-feed ${ARTICLE}{display:block!important;position:relative!important;width:100vw!important;max-width:none!important;
    height:100%!important;min-height:100%!important;max-height:100%!important;margin:0!important;padding:0!important;
    border-radius:0!important;overflow:hidden!important;background:#000 center/cover no-repeat}
  html.np-feed ${ARTICLE}.np-wide{background-size:contain}
  html.np-feed ${ARTICLE}>:not(.np-ov),html.np-feed ${ARTICLE}>:not(.np-ov) *{visibility:hidden!important}
  html.np-feed ${ARTICLE} :has(video){position:absolute!important;inset:0!important;width:100%!important;height:100%!important;
    max-width:none!important;max-height:none!important;min-width:0!important;min-height:0!important;margin:0!important;padding:0!important;
    border-radius:0!important;transform:none!important;aspect-ratio:auto!important}
  html.np-feed ${ARTICLE}>:not(.np-ov) video{visibility:visible!important;position:absolute!important;inset:0!important;width:100%!important;
    height:100%!important;max-width:none!important;max-height:none!important;object-fit:cover!important;border-radius:0!important;
    transform:none!important}
  html.np-feed ${ARTICLE}.np-wide>:not(.np-ov) video{object-fit:contain!important}

  .np-ov{position:absolute;inset:0;z-index:50;color:#fff;overflow:hidden;cursor:default;
    font-family:TikTokFont,"TikTok Sans",Arial,"Noto Sans",sans-serif;line-height:1.3;text-shadow:0 1px 3px rgba(0,0,0,.35)}
  .np-ov::before{content:"";position:absolute;left:0;right:0;top:0;height:170px;background:linear-gradient(rgba(0,0,0,.38),transparent)}
  .np-ov::after{content:"";position:absolute;left:0;right:0;bottom:0;height:360px;background:linear-gradient(transparent,rgba(0,0,0,.55))}
  .np-ov>*{z-index:2}
  .np-photos{position:absolute;inset:0;z-index:1!important;display:flex;background:#000;transition:transform .28s cubic-bezier(.2,.8,.2,1)}
  .np-photos img{flex:0 0 100%;width:100%;height:100%;object-fit:contain}
  .np-dots{position:absolute;left:0;right:0;bottom:14px;display:flex;gap:6px;justify-content:center}
  .np-dots i{width:7px;height:7px;border-radius:50%;background:rgba(255,255,255,.4)}
  .np-dots i.on{background:#fff}

  .np-rail{position:absolute;right:10px;bottom:26px;width:72px;display:flex;flex-direction:column;align-items:center;gap:20px}
  .np-btn{display:flex;flex-direction:column;align-items:center;gap:3px;font-size:17px;font-weight:600;min-width:64px;cursor:pointer}
  .np-btn .np-i{width:46px;height:46px;filter:drop-shadow(0 1px 3px rgba(0,0,0,.3));transition:transform .18s}
  .np-btn:active .np-i{transform:scale(.86)}
  .np-btn.on[data-a=like] .np-i{color:var(--np-pink)}
  .np-btn.on[data-a=save] .np-i{color:#face15}
  .np-btn.pop .np-i{animation:np-pop .34s}
  .np-face{position:relative;width:66px;height:66px;margin-bottom:14px;cursor:pointer}
  .np-face img{width:66px;height:66px;border-radius:50%;border:2px solid #fff;box-sizing:border-box;object-fit:cover;background:#333}
  .np-plus{position:absolute;left:50%;bottom:-13px;width:30px;height:30px;margin-left:-15px;border-radius:50%;background:var(--np-pink);
    display:grid;place-items:center;font-size:19px;transition:transform .25s,opacity .25s}
  .np-plus.done{transform:scale(0);opacity:0}
  .np-disc{width:62px;height:62px;border-radius:50%;background:radial-gradient(#2b2b2b 35%,#111 37%,#2b2b2b 60%,#111);display:grid;
    place-items:center;animation:np-spin 5s linear infinite;cursor:pointer;margin-top:4px}
  .np-disc img{width:34px;height:34px;border-radius:50%;object-fit:cover}
  .np-paused .np-disc{animation-play-state:paused}

  .np-cap{position:absolute;left:16px;right:98px;bottom:26px;font-size:20px}
  .np-who{display:flex;align-items:center;gap:7px;font-size:23px;font-weight:700;margin-bottom:7px;cursor:pointer}
  .np-who span{white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
  .np-who .np-i{color:#20d5ec;flex:none;font-size:19px}
  .np-who small{font-weight:400;font-size:18px;opacity:.8;white-space:nowrap}
  .np-desc{display:-webkit-box;-webkit-box-orient:vertical;-webkit-line-clamp:2;overflow:hidden;white-space:pre-line;overflow-wrap:anywhere;cursor:pointer}
  .np-desc b{font-weight:700}
  .np-open .np-desc{-webkit-line-clamp:14}
  .np-tag{display:inline-block;margin:0 6px 8px 0;padding:3px 9px;border-radius:5px;background:rgba(80,80,80,.62);font-size:16px;font-weight:600}
  .np-song{display:flex;align-items:center;gap:8px;margin-top:9px;font-size:19px;cursor:pointer}
  .np-song .np-i{flex:none;font-size:17px}
  .np-song div{overflow:hidden;white-space:nowrap;flex:1;mask-image:linear-gradient(90deg,#000 88%,transparent)}
  .np-song span{display:inline-block;padding-right:50px;animation:np-slide 9s linear infinite}
  .np-paused .np-song span{animation-play-state:paused}

  .np-seek{position:absolute;left:0;right:0;bottom:0;height:18px;cursor:pointer}
  .np-seek::before{content:"";position:absolute;left:0;right:0;bottom:0;height:3px;background:rgba(255,255,255,.28)}
  .np-seek i{position:absolute;left:0;bottom:0;height:3px;width:0;background:rgba(255,255,255,.85);border-radius:0 2px 2px 0}
  .np-seek.big::before,.np-seek.big i{height:8px}
  .np-time{position:absolute;left:0;right:0;bottom:150px;text-align:center;font-size:36px;font-weight:700}
  .np-seeking .np-cap,.np-seeking .np-rail{opacity:0}
  .np-pp{position:absolute;left:50%;top:50%;font-size:92px;margin:-46px;color:rgba(255,255,255,.62);transform:scale(1.5);opacity:0;
    transition:transform .16s,opacity .16s;pointer-events:none}
  .np-held .np-pp{transform:none;opacity:1}
  .np-burst{position:absolute;font-size:130px;margin:-65px;color:var(--np-pink);pointer-events:none;animation:np-burst .8s forwards}

  @keyframes np-spin{to{transform:rotate(360deg)}}
  @keyframes np-pop{0%{transform:scale(.4)}60%{transform:scale(1.22)}to{transform:scale(1)}}
  @keyframes np-slide{0%,12%{transform:none}to{transform:translateX(-100%)}}
  @keyframes np-burst{0%{transform:scale(.2) rotate(-12deg);opacity:0}18%{transform:scale(1.15) rotate(-12deg);opacity:1}
    30%{transform:scale(1) rotate(-12deg)}65%{opacity:1}to{transform:scale(1.5) translateY(-70px) rotate(-12deg);opacity:0}}
  @keyframes np-up{from{transform:translateY(100%)}}
  @keyframes np-a{0%,100%{transform:translateX(-13px)}50%{transform:translateX(13px)}}

  /* tabs along the top */
  .np-tabs{position:absolute;left:0;right:0;top:var(--np-top);height:52px;display:flex;justify-content:center;align-items:center;gap:30px;
    font-size:23px;font-weight:600;pointer-events:none!important;text-shadow:0 1px 4px rgba(0,0,0,.5)}
  .np-tabs>*{pointer-events:auto;cursor:pointer}
  .np-tabs span{opacity:.68;padding:8px 0;position:relative}
  .np-tabs span.on{opacity:1;font-weight:700}
  .np-tabs span.on::after{content:"";position:absolute;left:50%;bottom:1px;width:34px;margin-left:-17px;height:4px;border-radius:2px;background:#fff}
  .np-tabs .np-l,.np-tabs .np-r{position:absolute;font-size:33px;padding:8px 16px}
  .np-tabs .np-l{left:0}.np-tabs .np-r{right:0}

  /* tabs along the bottom */
  .np-nav{position:absolute;left:0;right:0;bottom:0;height:var(--np-nav);box-sizing:border-box;padding-bottom:var(--np-safe);display:flex;
    background:#000;color:#fff;border-top:1px solid rgba(255,255,255,.12)}
  .np-nav div{flex:1;display:flex;flex-direction:column;align-items:center;justify-content:center;gap:1px;font-size:14px;font-weight:600;opacity:.6;cursor:pointer}
  .np-nav div.on{opacity:1}
  .np-nav .np-i{font-size:31px}
  html.np-page .np-nav{background:var(--np-bg);color:var(--np-fg);border-color:var(--np-line)}

  /* profile, search and other pages */
  html.np-page body{padding-top:calc(var(--np-top) + 54px)!important;padding-bottom:var(--np-nav)!important;box-sizing:border-box;min-height:100vh;background:var(--np-bg)}
  html.np-page [id^="main-content"]{margin-left:0!important;width:100%!important;max-width:none!important}
  .np-bar{position:absolute;left:0;right:0;top:0;height:calc(var(--np-top) + 54px);box-sizing:border-box;padding:var(--np-top) 8px 0;display:flex;
    align-items:center;background:var(--np-bg);color:var(--np-fg);font-size:23px;font-weight:700}
  .np-bar>.np-i{font-size:32px;padding:9px;flex:none;cursor:pointer;box-sizing:content-box}
  .np-bar>div{flex:1;text-align:center;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
  .np-bar .np-lk{display:inline-block;vertical-align:-2px;font-size:19px;color:#17a95f;margin-right:6px}
  .np-find{display:flex;align-items:center;gap:8px;background:var(--np-soft);border-radius:10px;height:42px;padding:0 12px;margin:0 8px;color:#85868b;font-weight:400}
  .np-find input{flex:1;min-width:0;border:0;outline:0;background:none;font:400 20px TikTokFont,Arial,sans-serif;color:var(--np-fg);caret-color:var(--np-pink)}

  /* signing in: TikTok's own form, without the website around it */
  html.np-login body{padding-top:calc(var(--np-top) + 54px)!important;box-sizing:border-box;background:var(--np-bg)}
  html.np-login [data-e2e="feedback-entrance"],html.np-login footer{display:none!important}
  html.np-login [data-e2e="qr-code"]{transform:scale(1.35);transform-origin:50% 0;margin-bottom:90px!important}
  #login-modal{position:fixed!important;left:0!important;right:0!important;bottom:0!important;width:100vw!important;max-width:none!important;
    border-radius:26px 26px 0 0!important;padding-bottom:var(--np-safe)!important;background:var(--np-bg);animation:np-up .3s cubic-bezier(.2,.8,.2,1)}
  #loginModalContentContainer{width:100%!important;max-width:none!important}

  /* comments: TikTok's own panel as a sheet */
  .np-scrim{position:absolute;inset:0;background:rgba(0,0,0,.42)}
  .np-panel{position:fixed!important;left:0!important;right:0!important;top:auto!important;bottom:0!important;width:100vw!important;min-width:0!important;
    max-width:none!important;height:72vh!important;max-height:none!important;margin:0!important;box-sizing:border-box!important;z-index:1700!important;
    background:var(--np-bg)!important;border:0!important;border-radius:22px 22px 0 0!important;padding-bottom:var(--np-safe)!important;overflow:hidden!important;
    transform:none;animation:np-up .28s cubic-bezier(.2,.8,.2,1)}
  .np-panel>*{width:100%!important;max-width:none!important;box-sizing:border-box!important}

  .np-sheet{position:absolute;left:0;right:0;bottom:0;background:var(--np-bg);color:var(--np-fg);border-radius:22px 22px 0 0;padding:20px 18px calc(var(--np-safe) + 8px);
    animation:np-up .26s cubic-bezier(.2,.8,.2,1)}
  .np-sheet h3{margin:0 0 14px;font-size:21px;text-align:center}
  .np-row{display:flex;align-items:center;gap:16px;padding:14px 10px;font-size:21px;font-weight:600;border-radius:12px;cursor:pointer}
  .np-row:active{background:var(--np-soft)}
  .np-row .np-i{font-size:28px}
  .np-row.red{color:var(--np-pink)}
  .np-toast{position:absolute;left:50%;top:46%;transform:translate(-50%,-50%);background:rgba(40,40,40,.92);color:#fff;padding:14px 22px;border-radius:10px;
    font-size:20px;text-align:center;max-width:76vw;pointer-events:none!important}
  .np-load{position:absolute;inset:0;background:#000;display:grid;place-items:center;pointer-events:none!important}
  .np-spin{position:relative;width:60px;height:26px}
  .np-spin i{position:absolute;left:17px;width:26px;height:26px;border-radius:50%;mix-blend-mode:screen;animation:np-a .9s ease-in-out infinite}
  .np-spin i:first-child{background:var(--np-cyan)}
  .np-spin i:last-child{background:var(--np-pink);animation-delay:-.45s}
  .np-pull{position:absolute;left:0;right:0;top:calc(var(--np-top) + 60px);display:grid;place-items:center;pointer-events:none!important}
  `;

  // ---------- what's on screen ----------

  const S = { view: 'boot', drag: null, anim: 0, held: false, parked: false, volume: null, copy: null, act: null, tapAt: 0, tap: null,
    dragEnd: 0, stepAt: 0, sheet: null, born: Date.now() };
  const ui = el('div'), load = el('div', 'np-load', spinner()), nav = el('div', 'np-nav'), tabs = el('div', 'np-tabs'), bar = el('div', 'np-bar'),
    scrim = el('div', 'np-scrim'), pull = el('div', 'np-pull', spinner());
  ui.id = 'np-ui';
  scrim.hidden = pull.hidden = nav.hidden = tabs.hidden = bar.hidden = true;
  ui.append(tabs, bar, nav, scrim, pull, load);

  function spinner() { return el('div', 'np-spin', el('i'), el('i')); }

  function toast(text) {
    $$('.np-toast', ui).forEach(t => t.remove());
    const t = el('div', 'np-toast', text);
    ui.append(t);
    setTimeout(() => t.remove(), 1900);
  }

  const list = () => document.getElementById('column-list-container');
  const height = c => c.clientHeight || 1;
  const index = c => Math.round(c.scrollTop / height(c));
  const current = () => { const c = list(); return c && c.children[Math.min(index(c), c.children.length - 1)]; };
  const host = () => e2e('anchoring-chrome-host');

  /** TikTok's own control for this video: inside the video's block, or in the layer over the current one */
  function control(name, art) {
    return e2e(name, art) || (art === current() && host() ? e2e(name, host()) : null);
  }

  function pressReal(n) {
    if (!n) return false;
    const b = n.matches('button,a') ? n : $('button', n) || n;
    b.click();
    return true;
  }

  function me() {
    const d = document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__');
    if (!d) return null;
    if (me.from !== d) {
      me.from = d;
      me.user = null;
      try { me.user = JSON.parse(d.textContent).__DEFAULT_SCOPE__['webapp.app-context'].user || null; } catch (e) { /* page changed */ }
    }
    return me.user && me.user.uid ? me.user : null;
  }
  const signedIn = () => !!me() && !e2e('top-login-button');

  /** the look TikTok's page has right now */
  function dark() {
    const d = document.documentElement, t = d.getAttribute('data-theme') || d.getAttribute('data-tux-color-scheme');
    return t ? t === 'dark' : matchMedia('(prefers-color-scheme: dark)').matches;
  }

  const shown = n => { if (!n) return false; const r = n.getBoundingClientRect(); return r.width > 40 && r.height > 40; };

  /** a prompt from TikTok (sign-in, captcha, birthday, cookies): it has the screen until it's answered */
  function prompt() {
    return $$('#login-modal,[data-e2e="login-modal"],[role="dialog"],[class*="captcha"],[id*="captcha"],tiktok-cookie-banner')
      .find(n => !ui.contains(n) && !(S.panel && S.panel.contains(n)) && shown(n)) || null;
  }

  /** TikTok locks its page for guests until they sign in or answer its age question: then ours is locked too */
  const locked = () => { const a = document.getElementById('app'); return !!(a && a.inert) || !!prompt(); };

  function where() {
    const p = location.pathname;
    if (/^\/(login|signup)(\/|$)/.test(p)) return 'login';
    const c = list();
    if (c && c.querySelector(ARTICLE)) return 'feed';
    if ($('[id^="main-content"]') && !/^\/(foryou)?\/?$/.test(p) && !/\/(video|photo)\/\d+/.test(p)) return 'page';
    return Date.now() - S.born > 15000 && $('[id^="main-content"]') ? 'page' : 'boot';
  }

  // ---------- video details ----------

  const keyOf = n => { for (const k of Object.keys(n)) if (k.startsWith('__reactFiber$')) return k; return null; };

  function dig(v, id, depth, seen) {
    if (!v || typeof v !== 'object' || depth > 3 || v instanceof Node || seen.has(v)) return null;
    seen.add(v);
    if (typeof v.id === 'string' && typeof v.desc === 'string' && v.video && (v.author || v.nickname)) return !id || v.id === id ? v : null;
    let n = 0;
    for (const k in v) {
      if (++n > 60) break;
      let c;
      try { c = v[k]; } catch (e) { continue; }
      const r = dig(c, id, depth + 1, seen);
      if (r) return r;
    }
    return null;
  }

  /** the video's details as TikTok's page holds them (author, text, counts, liked, music), or null */
  const itemOf = guard(function (art) {
    const k = keyOf(art);
    if (!k) return null;
    let id = null, f = art[k];
    for (let i = 0; f && i < 8 && !id; i++, f = f.return) {
      const p = f.memoizedProps;
      if (p && typeof p.id === 'string' && /^\d{10,}$/.test(p.id)) id = p.id;
    }
    f = art[k];
    for (let i = 0; f && i < 8; i++, f = f.return) {
      const p = f.memoizedProps;
      if (p) for (const n in p) {
        if (n === 'children') continue;
        const r = dig(p[n], id, 0, new Set());
        if (r) return r;
      }
      let h = f.memoizedState;
      for (let n = 0; h && typeof h === 'object' && 'next' in h && n < 60; n++, h = h.next) {
        const r = dig(h.memoizedState, id, 0, new Set());
        if (r) return r;
      }
    }
    return null;
  });

  /** for entries without details (LIVE, or after TikTok changes its page): what's written on them, so swiping goes on */
  function plainItem(art) {
    if (!art.firstElementChild) return null;
    art.npSince = art.npSince || Date.now();
    if (Date.now() - art.npSince < 1500) return null;
    const a = $('a[href^="/@"]', art) || (art === current() && host() ? $('a[href^="/@"]', host()) : null);
    const name = a ? safe(a.getAttribute('href').slice(2).split(/[/?]/)[0]) : '';
    return { id: 'plain-' + (art.id || name), plain: true, desc: '', author: name, nickname: name, video: {}, stats: null };
  }

  const handle = it => String(typeof it.author === 'object' ? it.author.uniqueId : it.author || '');
  const pic = u => typeof u === 'string' && u.startsWith('https://') ? u : '';

  function count(n) {
    n = Number(n) || 0;
    const cut = (v, s) => (v >= 100 ? Math.floor(v) : Math.floor(v * 10) / 10).toString() + s;
    return n >= 1e9 ? cut(n / 1e9, 'B') : n >= 1e6 ? cut(n / 1e6, 'M') : n >= 1e4 ? cut(n / 1e3, 'K') : String(n);
  }

  function ago(sec) {
    const s = Date.now() / 1000 - Number(sec);
    if (!(s > 0)) return '';
    if (s < 3600) return Math.max(1, Math.floor(s / 60)) + 'm ago';
    if (s < 86400) return Math.floor(s / 3600) + 'h ago';
    if (s < 604800) return Math.floor(s / 86400) + 'd ago';
    const d = new Date(sec * 1000);
    return (d.getFullYear() === new Date().getFullYear() ? '' : d.getFullYear() + '-') + (d.getMonth() + 1) + '-' + d.getDate();
  }

  // ---------- one video's controls ----------

  function railButton(name, icn) {
    const b = el('div', 'np-btn', icon(icn), el('b', '', ''));
    b.dataset.a = name;
    return b;
  }

  function buildOverlay(art, it) {
    const o = el('div', 'np-ov'), a = it.author && typeof it.author === 'object' ? it.author : {};
    o.npItem = it;
    const w = it.video && it.video.width, h = it.video && it.video.height;
    const images = it.imagePost && Array.isArray(it.imagePost.images)
      ? it.imagePost.images.map(i => pic(i && i.imageURL && i.imageURL.urlList && i.imageURL.urlList[0])).filter(Boolean) : [];
    art.classList.toggle('np-wide', w && h ? w / h > .64 : false);
    const cover = pic(it.video && it.video.cover);
    if (cover) art.style.backgroundImage = 'url("' + cover.replace(/["\\\n]/g, encodeURIComponent) + '")';
    if (images.length) {
      const strip = el('div', 'np-photos');
      for (const u of images) { const i = el('img'); i.src = u; i.draggable = false; strip.append(i); }
      const dots = el('div', 'np-dots', ...images.slice(0, 20).map(() => el('i')));
      o.append(strip, dots);
      o.npPhoto = 0;
      o.npPhotoAt = Date.now();
    }

    const face = el('div', 'np-face'), img = el('img'), plus = el('div', 'np-plus', icon('plus'));
    const photo = pic(it.avatarThumb || a.avatarThumb);
    if (photo) img.src = photo; else img.style.visibility = 'hidden';
    img.draggable = false;
    face.dataset.a = 'author';
    plus.dataset.a = 'follow';
    face.append(img, plus);
    const disc = el('div', 'np-disc');
    disc.dataset.a = 'music';
    const art2 = it.music && pic(it.music.coverThumb);
    if (art2) { const d = el('img'); d.src = art2; d.draggable = false; disc.append(d); }
    o.append(el('div', 'np-rail', face, railButton('like', 'heart'), railButton('comment', 'comment'), railButton('save', 'save'), railButton('share', 'share'), disc));

    const cap = el('div', 'np-cap');
    // labels TikTok shows stay visible: ads, AI-made videos, safety notices
    if (it.isAd) cap.append(el('span', 'np-tag', 'Sponsored'));
    if (it.AIGCDescription) cap.append(el('span', 'np-tag', String(it.AIGCDescription)));
    for (const n of Array.isArray(it.warnInfo) ? it.warnInfo.slice(0, 2) : []) if (n && n.text) cap.append(el('span', 'np-tag', String(n.text)));
    const who = el('div', 'np-who', el('span', '', String(it.nickname || a.nickname || handle(it))));
    if (it.verified || a.verified) who.append(icon('verified'));
    if (it.createTime) who.append(el('small', '', '· ' + ago(it.createTime)));
    who.dataset.a = 'author';
    cap.append(who);
    if (it.desc) {
      const d = el('div', 'np-desc');
      for (const part of it.desc.split(/([#@][\p{L}\p{M}\p{N}_.]+)/u)) {
        if (/^[#@]./.test(part)) { const b = el('b', '', part); b.dataset.a = 'tag'; d.append(b); } else d.append(part);
      }
      d.dataset.a = 'more';
      cap.append(d);
    }
    if (it.music && it.music.title) {
      const s = el('div', 'np-song', icon('note'), el('div', '', el('span', '', it.music.title + (it.music.authorName ? ' - ' + it.music.authorName : ''))));
      s.dataset.a = 'music';
      cap.append(s);
    }
    const seek = el('div', 'np-seek', el('i'));
    o.append(cap, seek, el('div', 'np-pp', icon('play')));
    for (const t of ['click', 'mousedown', 'mouseup', 'dblclick', 'contextmenu']) o.addEventListener(t, e => { e.stopPropagation(); if (t === 'click') tapped(e, art, o); });
    return o;
  }

  function mark(o, name, on, text) {
    const b = $('[data-a="' + name + '"]', o);
    if (!b) return;
    if (!(b.npUntil > Date.now())) b.classList.toggle('on', !!on);
    const t = b.lastChild;
    if (text != null && t.textContent !== text) t.textContent = text;
  }

  /** copies like, save, follow and counts from TikTok's page to our buttons */
  function sync(art, o, it) {
    const st = it.stats || it.statsV2 || {};
    const like = control('like-icon', art), pressed = like && like.getAttribute('aria-pressed');
    const n = (name, v) => { const c = control(name, art); return c && c.textContent && c.textContent.length < 9 ? c.textContent : it.plain ? '' : count(v); };
    mark(o, 'like', pressed != null ? pressed === 'true' : it.digged, n('like-count', st.diggCount));
    mark(o, 'comment', false, n('comment-count', st.commentCount));
    mark(o, 'save', it.collected, n('favorite-count', st.collectCount));
    mark(o, 'share', false, n('share-count', st.shareCount));
    if (art === current()) {
      const f = followButton(art), plus = $('.np-plus', o);
      if (plus && !(plus.npUntil > Date.now())) plus.classList.toggle('done', !f || (me() && me().uniqueId === handle(it)));
    }
  }

  const followButton = art => control('feed-follow', art) || control('cinema-video-info-follow', art);

  function mount() {
    const c = list();
    if (!c) return;
    const at = index(c);
    for (let i = Math.max(0, at - 1); i <= Math.min(c.children.length - 1, at + 2); i++) {
      const art = c.children[i];
      if (!art.matches(ARTICLE)) continue;
      let o = art.npOv;
      const it = itemOf(art) || plainItem(art);
      if (!it) { if (o && !o.isConnected) art.append(o); continue; }
      if (!it.plain) art.npSince = 0;
      if (!o || o.npItem.id !== it.id && !(it.plain && !o.npItem.plain && o.isConnected)) {
        if (o) o.remove();
        o = art.npOv = buildOverlay(art, it);
      }
      if (o.parentNode !== art) art.append(o);
      o.npItem = it;
      sync(art, o, it);
    }
  }

  // ---------- playing ----------

  const media = art => art && ($('video', art) || $('audio', art));

  function progress() {
    const art = current(), o = art && art.npOv, v = media(art);
    if (!o) return;
    const paused = !v || v.paused;
    o.classList.toggle('np-paused', paused);
    o.classList.toggle('np-held', S.held && paused);
    if (v && v.videoWidth) art.classList.toggle('np-wide', v.videoWidth / v.videoHeight > .64);
    if (v && v.duration > 0 && !(S.drag && S.drag.mode === 'seek')) $('.np-seek i', o).style.width = (v.currentTime / v.duration * 100).toFixed(2) + '%';
    if (o.npPhoto != null) {
      if (!paused && Date.now() - o.npPhotoAt > 3000 && !S.drag) photo(o, o.npPhoto + 1, true);
      $$('.np-dots i', o).forEach((d, i) => d.classList.toggle('on', i === o.npPhoto));
    }
    if (v && S.volume != null && !S.parked) {
      if (v.muted) v.muted = false;
      if (Math.abs(v.volume - S.volume) > .01) v.volume = S.volume;
    }
  }

  function photo(o, n, wrap) {
    const strip = $('.np-photos', o), max = strip.children.length - 1;
    o.npPhoto = wrap && n > max ? 0 : Math.max(0, Math.min(max, n));
    o.npPhotoAt = Date.now();
    strip.style.transition = '';
    strip.style.transform = 'translateX(' + -100 * o.npPhoto + '%)';
  }

  function togglePlay() {
    const v = media(current());
    if (!v) return;
    S.held = !v.paused;
    if (v.paused) { const p = v.play(); if (p) p.catch(() => {}); } else v.pause();
    progress();
  }

  function pauseAll() { $$('video,audio').forEach(v => { if (!v.paused) v.pause(); }); }

  // the page starts videos by itself: not while the phone is put away, and not a video the user paused
  document.addEventListener('play', e => {
    const v = e.target;
    if (S.parked) v.pause();
    else if (S.volume != null) { v.muted = false; v.volume = S.volume; }
    if (v === media(current())) S.held = false;
  }, true);

  // ---------- swiping ----------

  function glide(c, to) {
    const from = c.scrollTop, end = to * height(c), start = performance.now(), ms = Math.min(360, 190 + Math.abs(end - from) * .16), id = ++S.anim;
    if (index(c) !== to) S.held = false;
    S.gliding = true;
    const frame = now => {
      if (id !== S.anim) return;
      const t = Math.min(1, (now - start) / ms), k = 1 - Math.pow(1 - t, 3);
      c.scrollTop = from + (end - from) * k;
      if (t < 1) requestAnimationFrame(frame);
      else { S.gliding = false; mount(); }
    };
    requestAnimationFrame(frame);
  }

  function step(d) {
    const c = list(), now = Date.now();
    if (!c || S.view !== 'feed' || S.panel || locked() || now - S.stepAt < 240) return;
    S.stepAt = now;
    const to = index(c) + (d > 0 ? 1 : -1);
    if (to >= 0 && to < c.children.length) glide(c, to);
  }

  /** the nearest thing around n that scrolls in this direction */
  function scroller(n, sideways) {
    for (; n && n !== document.body && n !== document.documentElement; n = n.parentElement) {
      const s = getComputedStyle(n);
      if (sideways ? n.scrollWidth > n.clientWidth + 2 && /auto|scroll/.test(s.overflowX) : n.scrollHeight > n.clientHeight + 2 && /auto|scroll/.test(s.overflowY)) return n;
    }
    return sideways ? null : document.scrollingElement;
  }

  const editable = n => !!n && n.nodeType === 1 && (n.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(n.tagName));

  addEventListener('pointerdown', guard(e => {
    if (e.button !== 0) return;
    const t = e.target, ask = prompt();
    S.drag = null;
    if (ask && ask.contains(t) && !t.closest('.np-ov')) return; // TikTok's prompts (and captcha sliders) get the real thing
    if (editable(t)) return;
    const d = { x: e.clientX, y: e.clientY, at: performance.now(), mode: null, kind: 'scroll', el: t, moves: [[performance.now(), e.clientY, e.clientX]] };
    const ov = t.closest('.np-ov');
    if (ov) {
      const c = list();
      ++S.anim;
      S.gliding = false;
      d.kind = 'feed';
      d.ov = ov;
      d.top = c.scrollTop;
      d.from = index(c);
      if (t.closest('.np-seek')) { d.mode = 'seek'; seekTo(d, e.clientX); }
    } else if (ui.contains(t)) d.kind = 'ui';
    cancelAnimationFrame(S.coast);
    S.drag = d;
  }), true);

  addEventListener('pointermove', guard(e => {
    const d = S.drag;
    if (!d) return;
    if (!(e.buttons & 1)) { release(); return; }
    const dx = e.clientX - d.x, dy = e.clientY - d.y;
    d.moves.push([performance.now(), e.clientY, e.clientX]);
    if (d.moves.length > 8) d.moves.shift();
    if (!d.mode) {
      if (Math.hypot(dx, dy) < 9) return;
      const flat = Math.abs(dx) > Math.abs(dy) * 1.3;
      if (d.kind === 'feed') d.mode = !flat ? 'swipe' : d.ov.npPhoto != null ? 'photo' : 'none';
      else if (d.kind === 'ui') d.mode = 'none';
      else {
        d.scroll = scroller(d.el, flat);
        d.mode = d.scroll ? flat ? 'pan' : 'scroll' : 'none';
        if (d.scroll) d.start = flat ? d.scroll.scrollLeft : d.scroll.scrollTop;
        d.closes = !flat && S.panel && S.panel.contains(d.el) && d.start <= 0;
      }
    }
    if (d.mode === 'swipe') {
      const c = list(), want = d.top - dy;
      c.scrollTop = want;
      const over = want < 0 ? Math.min(150, -want * .4) : 0;
      c.style.translate = over ? '0 ' + over + 'px' : '';
      pull.hidden = over < 20;
      d.refresh = over >= 70;
      pull.style.opacity = String(Math.min(1, over / 70));
    } else if (d.mode === 'photo') {
      const strip = $('.np-photos', d.ov);
      strip.style.transition = 'none';
      strip.style.transform = 'translateX(calc(' + -100 * d.ov.npPhoto + '% + ' + dx + 'px))';
    } else if (d.mode === 'seek') seekTo(d, e.clientX);
    else if (d.mode === 'pan') d.scroll.scrollLeft = d.start - dx;
    else if (d.mode === 'scroll') {
      if (d.closes && dy > 0) S.panel.style.transform = 'translateY(' + dy + 'px)';
      else d.scroll.scrollTop = d.start - dy;
    }
  }), true);

  function speed(d, axis) {
    const now = performance.now(), m = d.moves.filter(p => now - p[0] < 110);
    return m.length < 2 ? 0 : (m[m.length - 1][axis] - m[0][axis]) / Math.max(8, m[m.length - 1][0] - m[0][0]);
  }

  const release = guard(function () {
    const d = S.drag;
    S.drag = null;
    if (!d || !d.mode) return;
    S.dragEnd = performance.now();
    const last = d.moves[d.moves.length - 1], dy = last[1] - d.y, dx = last[2] - d.x;
    if (d.mode === 'swipe') {
      const c = list(), v = speed(d, 1);
      c.style.translate = '';
      pull.hidden = true;
      if (d.refresh) { load.hidden = false; location.reload(); return; }
      let to = d.from;
      if (dy < -height(c) * .2 || v < -.45 && dy < 0) to++;
      else if (dy > height(c) * .2 || v > .45 && dy > 0) to--;
      glide(c, Math.max(0, Math.min(c.children.length - 1, to)));
    } else if (d.mode === 'photo') photo(d.ov, d.ov.npPhoto + (dx < -70 || speed(d, 2) < -.4 ? 1 : dx > 70 || speed(d, 2) > .4 ? -1 : 0));
    else if (d.mode === 'seek') { $('.np-seek', d.ov).classList.remove('big'); d.ov.classList.remove('np-seeking'); $$('.np-time', d.ov).forEach(t => t.remove()); }
    else if (d.closes && dy > 0) { S.panel.style.transform = ''; if (dy > 110 || speed(d, 1) > .6) closeComments(); }
    else if (d.mode === 'scroll') {
      let v = speed(d, 1) * 16.7, s = d.scroll;
      const coast = () => { v *= .95; if (Math.abs(v) < .4) return; s.scrollTop -= v; S.coast = requestAnimationFrame(coast); };
      if (Math.abs(v) > 1) S.coast = requestAnimationFrame(coast);
    }
  });
  addEventListener('pointerup', release, true);
  addEventListener('pointercancel', release, true);
  addEventListener('blur', release);
  addEventListener('dragstart', e => { if (!prompt()) e.preventDefault(); }, true);

  function seekTo(d, x) {
    const v = media(current()), seek = $('.np-seek', d.ov);
    if (!v || !(v.duration > 0)) return;
    const f = Math.max(0, Math.min(1, x / innerWidth)), mmss = s => Math.floor(s / 60) + ':' + String(Math.floor(s % 60)).padStart(2, '0');
    v.currentTime = f * v.duration;
    seek.classList.add('big');
    d.ov.classList.add('np-seeking');
    seek.firstChild.style.width = f * 100 + '%';
    let t = $('.np-time', d.ov);
    if (!t) d.ov.append(t = el('div', 'np-time'));
    t.textContent = mmss(f * v.duration) + ' / ' + mmss(v.duration);
  }

  addEventListener('wheel', guard(e => {
    if (S.view !== 'feed' || prompt() || S.panel && S.panel.contains(e.target)) return;
    e.preventDefault();
    e.stopImmediatePropagation();
    if (!S.sheet && Math.abs(e.deltaY) > 3) step(e.deltaY);
  }), { capture: true, passive: false });

  // the end of a swipe isn't a click; links that leave TikTok stay closed
  addEventListener('click', guard(e => {
    if (e.isTrusted && performance.now() - S.dragEnd < 60) { e.preventDefault(); e.stopImmediatePropagation(); return; }
    const a = e.target.closest && e.target.closest('a[href]');
    if (!a || prompt() || S.view === 'login') return;
    const u = new URL(a.href, location.href);
    if (!/(^|\.)tiktok\.com$/.test(u.hostname) || u.pathname.startsWith('/link/')) {
      e.preventDefault();
      e.stopImmediatePropagation();
      toast("Links to other sites don't open on the phone");
    } else if (a.target === '_blank') { e.preventDefault(); e.stopImmediatePropagation(); go(u.href); }
  }), true);

  // ---------- taps ----------

  function tapped(e, art, o) {
    if (S.panel) return;
    const b = e.target.closest('[data-a]'), a = b && b.dataset.a, it = o.npItem;
    if (a === 'like') { pressLike(o, art); return; }
    if (a === 'comment') { pressReal(control('comment-icon', art)); S.wantPanel = Date.now(); return; }
    if (a === 'save') { flash(b, !b.classList.contains('on')); pressReal(control('favorite-icon', art)); return; }
    if (a === 'share') { shareSheet(it); return; }
    if (a === 'follow') { b.npUntil = Date.now() + 1500; b.classList.add('done'); pressReal(followButton(art)); return; }
    if (a === 'author') { if (handle(it)) go('/@' + encodeURIComponent(handle(it))); return; }
    if (a === 'music') { const m = control('video-music', art) || $('a[href*="/music/"]', host() || art); if (m) go(m.href); return; }
    if (a === 'tag') { const t = b.textContent; go(t[0] === '#' ? '/tag/' + encodeURIComponent(t.slice(1)) : '/@' + encodeURIComponent(t.slice(1))); return; }
    if (a === 'more') { o.classList.toggle('np-open'); return; }
    if (e.target.closest('.np-seek')) return;
    // one tap pauses, two like
    const now = performance.now();
    if (now - S.tapAt < 280) {
      clearTimeout(S.tap);
      S.tapAt = 0;
      const r = o.getBoundingClientRect(), h = el('div', 'np-burst', icon('heart'));
      h.style.left = e.clientX - r.left + 'px';
      h.style.top = e.clientY - r.top + 'px';
      o.append(h);
      setTimeout(() => h.remove(), 820);
      if (!$('[data-a=like]', o).classList.contains('on')) pressLike(o, art);
    } else {
      S.tapAt = now;
      clearTimeout(S.tap);
      S.tap = setTimeout(togglePlay, 285);
    }
  }

  function flash(b, on) {
    b.classList.toggle('on', on);
    b.classList.remove('pop');
    void b.offsetWidth;
    b.classList.add('pop');
    b.npUntil = Date.now() + 1200; // then it shows what TikTok says
  }

  function pressLike(o, art) {
    const b = $('[data-a=like]', o);
    flash(b, !b.classList.contains('on'));
    pressReal(control('like-icon', art));
  }

  // ---------- comments ----------

  function findPanel() {
    const side = e2e('comment-sidebar');
    if (side) return side;
    const c = list();
    for (let n = c; n && n !== document.body; n = n.parentElement) {
      const p = n.parentElement;
      if (!p) break;
      for (const s of p.children) {
        if (s !== n && s !== host() && !s.contains(c) && !ui.contains(s)
          && s.querySelector('[data-e2e="comment-level-1"],[data-e2e="comment-input"],[data-e2e="comment-list-scroll-container"]')) return s;
      }
    }
    return null;
  }

  function panels() {
    const p = S.view === 'feed' ? findPanel() : null, open = p && (p.classList.contains('np-panel') || p.getBoundingClientRect().width > 8 || Date.now() - (S.wantPanel || 0) < 4000);
    if (S.panel && S.panel !== (open ? p : null)) { S.panel.classList.remove('np-panel'); S.panel.style.transform = ''; }
    S.panel = open ? p : null;
    if (S.panel) S.panel.classList.add('np-panel');
    scrim.hidden = !S.panel && !S.sheet;
  }

  function closeComments() {
    const p = S.panel;
    if (!p) return;
    const r = p.getBoundingClientRect();
    const x = $$('button,[role="button"]', p).filter(b => {
      const q = b.getBoundingClientRect();
      return q.width > 0 && q.top < r.top + 90 && q.left > r.left + r.width * .7 && b.querySelector('svg');
    }).pop();
    p.classList.remove('np-panel');
    S.wantPanel = 0;
    if (!pressReal(x)) pressReal(control('comment-icon', current()));
    setTimeout(tick, 120);
  }

  // ---------- our sheets ----------

  function sheet(title, rows) {
    closeSheet();
    const s = S.sheet = el('div', 'np-sheet', el('h3', '', title));
    for (const [icn, text, run, red] of rows) {
      const r = el('div', 'np-row' + (red ? ' red' : ''), icon(icn), text);
      r.addEventListener('click', () => { closeSheet(); run(); });
      s.append(r);
    }
    scrim.hidden = false;
    ui.append(s);
  }

  function closeSheet() {
    if (S.sheet) S.sheet.remove();
    S.sheet = null;
    scrim.hidden = !S.panel;
  }

  function shareSheet(it) {
    if (it.plain) { toast("This one can't be shared"); return; }
    sheet('Share', [
      ['link', 'Copy link', () => {
        S.copy = 'https://www.tiktok.com/@' + encodeURIComponent(handle(it)) + '/' + (it.imagePost ? 'photo' : 'video') + '/' + it.id;
        toast('Link copied');
      }],
      ['close', 'Cancel', () => {}]
    ]);
  }

  scrim.addEventListener('click', () => { if (S.sheet) closeSheet(); else closeComments(); });

  // ---------- getting around ----------

  function go(url) {
    const u = new URL(url, location.origin);
    if (u.protocol !== 'https:' || !/(^|\.)tiktok\.com$/.test(u.hostname)) return;
    load.hidden = false;
    // TikTok's own link keeps the page running; otherwise load it
    const a = $$('.np-side a[href]').find(l => l.pathname === u.pathname && !u.search);
    if (a) a.click(); else location.assign(u.href);
    S.born = Date.now();
    setTimeout(tick, 80);
  }

  function back() {
    if (S.sheet) { closeSheet(); return; }
    if (S.panel) { closeComments(); return; }
    if (S.view === 'login' || !home()) {
      const inside = document.referrer.startsWith(location.origin) || history.state && history.length > 2;
      if (inside && S.view !== 'login') { load.hidden = false; S.born = Date.now(); history.back(); setTimeout(tick, 150); } else go('/foryou');
    }
  }
  const home = () => S.view === 'feed' && /^\/(foryou|following|friends)?\/?$/.test(location.pathname);

  function drawChrome() {
    const p = location.pathname, v = S.view, at = home() ? 'home' : /^\/friends/.test(p) ? 'friends' : /^\/(explore|search|tag)/.test(p) ? 'discover'
      : me() && p.toLowerCase().startsWith('/@' + String(me().uniqueId).toLowerCase()) ? 'me' : '';
    const key = [v, p, location.search, !!me(), !!e2e('nav-friends')].join('|');
    nav.hidden = v !== 'feed' && v !== 'page';
    tabs.hidden = v !== 'feed';
    bar.hidden = v !== 'page' && v !== 'login';
    if (key === S.chrome) return;
    S.chrome = key;

    const tab = (name, icn, text, run) => { const d = el('div', at === name ? 'on' : '', icon(icn), text); d.addEventListener('click', run); return d; };
    nav.replaceChildren(...[
      tab('home', 'home', 'Home', () => at === 'home' ? location.reload() : go('/foryou')),
      e2e('nav-friends') ? tab('friends', 'friends', 'Friends', () => go('/friends')) : null,
      tab('discover', 'discover', 'Discover', () => go('/explore')),
      tab('me', 'person', 'Profile', () => me() && me().uniqueId ? go('/@' + encodeURIComponent(me().uniqueId)) : go('/login'))
    ].filter(Boolean));

    if (home()) {
      const t = (text, path, on) => { const s = el('span', on ? 'on' : '', text); if (!on) s.addEventListener('click', () => go(path)); return s; };
      const find = el('div', 'np-r', icon('search'));
      find.addEventListener('click', () => go('/explore'));
      tabs.replaceChildren(t('Following', '/following', /^\/following/.test(p)), t('For You', '/foryou', /^\/(foryou)?\/?$/.test(p)), find);
    } else {
      const b = el('div', 'np-l', icon('back'));
      b.addEventListener('click', back);
      tabs.replaceChildren(b);
    }

    const b = icon(v === 'login' ? 'close' : 'back');
    b.addEventListener('click', back);
    if (v === 'login') {
      bar.replaceChildren(b, el('div', '', icon('lock', 'np-lk'), location.hostname.replace(/^www\./, '')), el('span'));
      bar.lastChild.style.width = '50px';
    } else if (at === 'discover') {
      const f = el('input'), box = el('div', 'np-find', icon('search'), f);
      f.placeholder = 'Search';
      f.maxLength = 200;
      f.spellcheck = false;
      f.value = new URLSearchParams(location.search).get('q') || (p.startsWith('/tag/') ? '#' + safe(p.slice(5)) : '');
      f.addEventListener('keydown', e => { e.stopPropagation(); if (e.key === 'Enter' && f.value.trim()) { f.blur(); go('/search?q=' + encodeURIComponent(f.value.trim())); } });
      bar.replaceChildren(b, box);
    } else {
      const m = at === 'me' ? icon('menu') : el('span');
      if (at === 'me') m.addEventListener('click', () => sheet('TikTok', [['person', 'Log out on this phone', () => { S.act = 'logout'; load.hidden = false; }, true], ['close', 'Cancel', () => {}]]));
      else m.style.width = '50px';
      bar.replaceChildren(b, el('div', '', p.startsWith('/@') ? safe(p.split('/')[1]) : 'TikTok'), m);
    }
  }

  const safe = s => { try { return decodeURIComponent(s); } catch (e) { return s; } };

  // ---------- keeping up with the page ----------

  const tick = guard(function () {
    if (!document.documentElement) return;
    if (!ui.isConnected) document.documentElement.append(ui);
    if (!style.isConnected) (document.head || document.documentElement).append(style);
    const v = where();
    if (v !== S.view) {
      S.view = v;
      closeSheet();
      for (const n of ['feed', 'page', 'login']) document.documentElement.classList.toggle('np-' + n, n === v);
    }
    document.documentElement.classList.add('np');
    document.documentElement.classList.toggle('np-dark', dark());
    load.hidden = v !== 'boot' || !!prompt();
    // the website's side menu
    const link = e2e('nav-foryou'), main = $('[id^="main-content"]');
    if (link && main && !link.closest('.np-side')) {
      let n = link;
      while (n.parentElement && !n.parentElement.contains(main)) n = n.parentElement;
      if (n.parentElement) n.classList.add('np-side');
    }
    if (v === 'login') {
      // and its header: the phone shows the address in its place
      let n = e2e('tiktok-logo');
      while (n && n.parentElement && n.parentElement.getBoundingClientRect().height < 100) n = n.parentElement;
      if (n && n.getBoundingClientRect().top < 20 && n.getBoundingClientRect().height < 100) n.classList.add('np-side');
    }
    if (v === 'feed') {
      const c = list();
      if (!S.drag && !S.gliding && Math.abs(c.scrollTop - index(c) * height(c)) > 1) c.scrollTop = index(c) * height(c);
      mount();
      progress();
    }
    panels();
    drawChrome();
    if (S.parked) pauseAll();
    // the phone is gone (the game crashed?): stop playing to nobody
    if (S.heard && Date.now() - S.heard > 600000) location.replace('about:blank');
  });

  // ---------- the phone's side ----------

  window.__np = Object.freeze({
    /** what the phone needs to know, as JSON; copy and act are handed over once */
    state: () => {
      S.heard = Date.now();
      const ask = prompt(), a = document.activeElement, copy = S.copy, act = S.act;
      S.copy = S.act = null;
      return JSON.stringify({ v: 1, view: S.view, ready: S.view !== 'boot' || !!ask, prompt: !!ask, typing: editable(a),
        back: !!(S.sheet || S.panel) || S.view !== 'boot' && !home(), light: (S.view === 'page' || S.view === 'login') && !dark(), plays: PLAYS, signedIn: signedIn(), copy, act });
    },
    step: guard(step),
    side: guard(d => { const c = current(); if (!locked() && c && c.npOv && c.npOv.npPhoto != null) photo(c.npOv, c.npOv.npPhoto + d); }),
    toggle: guard(() => { if (S.view === 'feed' && !locked()) togglePlay(); }),
    like: guard(() => { const c = current(); if (S.view === 'feed' && !locked() && c && c.npOv) pressLike(c.npOv, c); }),
    back: guard(back),
    volume: guard(v => { S.volume = Math.max(0, Math.min(1, Number(v) || 0)); progress(); }),
    park: guard(on => {
      const was = S.parked;
      S.heard = Date.now();
      S.parked = !!on;
      if (on) { S.resume = was ? S.resume : !S.held; pauseAll(); }
      else if (was && S.resume && S.view === 'feed') { const v = media(current()); if (v) v.play().catch(() => {}); }
    })
  });

  const style = el('style');
  style.textContent = CSS;
  tick();
  setInterval(tick, 200);
})();
