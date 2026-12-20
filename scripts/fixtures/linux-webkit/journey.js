// Injected by the test harness before React starts. The installed build supplies all UI code.
(() => {
  if (location.protocol !== "http:") return;
  const reply = "是 0元的，还是 29u 的那个吗？115 本来就是没会员基本用不了的";
  const mainBody =
    "<p>还是不太一样。115 从一开始就基本是无VIP不可用的状态；123 是朝令夕改根本不考虑用户…</p>" +
    "<p>115 没有 vip 能干啥，所以我一直也没用过 115</p>";
  const topic = { id: 711, title: "Ubuntu 中文回复", posts_count: 2 };
  const posts = [
    { id: 701, post_number: 1, username: "alice", cooked: mainBody, reply_count: 1 },
    { id: 702, post_number: 2, username: "bob", cooked: "<p>" + reply + "</p>", reply_to_post_number: 1 },
  ];
  const searchPages = [];
  let callbackId = 0;
  let themeSaves = 0;
  const preferences = { appearance: "dark", autoOpenFirstTopic: false, enableAnimations: true };

  function response(url) {
    if (url.pathname === "/latest.json") return { topic_list: { topics: [topic] } };
    if (url.pathname.endsWith("/replies.json")) return [posts[1]];
    if (url.pathname.startsWith("/t/711")) return { ...topic, post_stream: { stream: [701, 702], posts } };
    if (url.pathname === "/search.json") {
      const page = Number(url.searchParams.get("page"));
      searchPages.push(page);
      const topics = Array.from({ length: 16 }, (_, i) => {
        const id = 800 + (page - 1) * 16 + i;
        return { id, title: "搜索命中 " + id };
      });
      return { topics, posts: topics.map(t => ({ id: t.id, topic_id: t.id, post_number: 1, username: "reader" })),
        grouped_search_result: { more_full_page_results: page === 1 } };
    }
    const hit = url.pathname.match(/^\/t\/(8\d\d)(?:[/.]|$)/);
    if (hit) {
      const id = Number(hit[1]);
      return { id, title: "搜索命中 " + id, posts_count: 1, post_stream: { stream: [id],
        posts: [{ id, post_number: 1, username: "reader", cooked: "<p>正文 " + id + "</p>" }] } };
    }
    return {};
  }

  window.__TAURI_EVENT_PLUGIN_INTERNALS__ = { unregisterListener() {} };
  window.__TAURI_INTERNALS__ = {
    metadata: { currentWindow: { label: "main" }, currentWebview: { label: "main" } },
    transformCallback: () => ++callbackId, unregisterCallback() {}, convertFileSrc: path => path,
    async invoke(cmd, args) {
      if (cmd === "bootstrap_state") return { platform: "linux", isAuthorized: true,
        state: { currentUser: { userId: 42, username: "reader" }, preferences } };
      if (cmd === "save_preferences") {
        if (preferences.appearance !== args.preferences.appearance) themeSaves++;
        Object.assign(preferences, args.preferences);
      }
      if (cmd === "site_request") return { status: 200, body: JSON.stringify(response(new URL(args.url))) };
      return {};
    },
  };

  const pause = ms => new Promise(resolve => setTimeout(resolve, ms));
  async function captureShot(name) {
    const handler = window.webkit?.messageHandlers?.captureShot;
    if (!handler) return;
    await new Promise(resolve => {
      let settled = false;
      const done = () => {
        if (settled) return;
        settled = true;
        window.__lindoResolveCapture = null;
        resolve();
      };
      window.__lindoResolveCapture = done;
      setTimeout(done, 4000);
      requestAnimationFrame(() => requestAnimationFrame(() => handler.postMessage(name)));
    });
  }
  async function until(description, find) {
    for (let attempt = 0; attempt < 100; attempt++) {
      const found = find();
      if (found) return found;
      await pause(50);
    }
    throw new Error("Timed out waiting for " + description);
  }
  function check(value, message) { if (!value) throw new Error(message); }
  function button(label, root = document) {
    return [...root.querySelectorAll("button")].find(el => el.textContent.trim() === label && el.getClientRects().length);
  }
  function childReply() {
    return [...document.querySelectorAll(".lindo-cooked-reply")].find(el => el.innerText.includes(reply));
  }
  function mainPost() {
    return [...document.querySelectorAll(".lindo-cooked")].find(
      el => !el.classList.contains("lindo-cooked-reply") && el.innerText.includes("123 是朝令夕改")
    );
  }
  function assertNoGlyphOverlap(container, label) {
    const style = getComputedStyle(container);
    check(style.fontFamily.includes("Noto Sans CJK SC"), `unexpected ${label} font: ${style.fontFamily}`);
    check(style.letterSpacing === "normal" || style.letterSpacing === "0px",
      `${label} must disable fractional letter-spacing on Linux, got: ${style.letterSpacing}`);
    check(style.fontKerning === "none",
      `${label} must disable font-kerning on Linux WebKitGTK, got: ${style.fontKerning}`);
    // Verify WebKitGTK text-autospace is disabled (forcing no-autospace changes width by < 0.05px).
    const probe = document.createElement("span");
    probe.textContent = "115 没有 vip 能干啥 123 是朝令夕改 过 115 是0元的 29u";
    probe.style.cssText = "position:absolute;white-space:nowrap;visibility:hidden";
    container.append(probe);
    const currentWidth = probe.getBoundingClientRect().width;
    probe.style.setProperty("text-autospace", "no-autospace");
    const noAutospaceWidth = probe.getBoundingClientRect().width;
    probe.remove();
    check(Math.abs(currentWidth - noAutospaceWidth) < 0.05,
      `${label} still had active text-autospace on Linux (delta=${currentWidth - noAutospaceWidth})`);

    // Measure every glyph box in every paragraph and verify adjacent glyphs on the same line never overlap.
    const range = document.createRange();
    for (const p of container.querySelectorAll("p")) {
      const textNode = p.firstChild;
      if (!textNode || textNode.nodeType !== Node.TEXT_NODE) continue;
      const content = textNode.textContent || "";
      let prev = null;
      let prevCh = "";
      for (let i = 0; i < content.length; i++) {
        const ch = content[i];
        range.setStart(textNode, i);
        range.setEnd(textNode, i + 1);
        const rect = range.getBoundingClientRect();
        if (!ch.trim()) {
          prev = null;
          prevCh = "";
          continue;
        }
        check(rect.width > 0 && rect.height > 0, `empty glyph bounds in ${label}: ${ch}`);
        if (prev && Math.abs(rect.top - prev.top) < Math.max(rect.height, prev.height) * 0.5) {
          const minNextLeft = prev.left + prev.width * 0.65;
          check(rect.left >= minNextLeft,
            `glyph overlap in ${label} between '${prevCh}' [${prev.left.toFixed(1)}, ${prev.right.toFixed(1)}] and '${ch}' [${rect.left.toFixed(1)}, ${rect.right.toFixed(1)}]`);
        }
        prev = rect;
        prevCh = ch;
      }
    }
  }
  async function checkThemeAndFonts() {
    (await until("home topic", () => document.querySelector('[data-topic-id="711"]'))).click();
    (await until("expand reply", () => button("1 条回复"))).click();
    await document.fonts.ready;
    await until("painted Chinese post and reply", () => {
      const post = mainPost();
      const child = childReply();
      if (!post || !post.getBoundingClientRect().width || !child || !child.getBoundingClientRect().width) return false;
      assertNoGlyphOverlap(post, "dark main post");
      assertNoGlyphOverlap(child, "dark nested reply");
      return true;
    });
    await captureShot("linux-typography-dark");

    for (let i = 1; i <= 12; i++) {
      const dark = i % 2 === 0;
      const label = dark ? "切换为深色外观" : "切换为浅色外观";
      (await until(label, () => document.querySelector('aside button[title="' + label + '"]'))).click();
      await until("theme change " + i, () => themeSaves === i && document.documentElement.classList.contains("dark") === dark);
      if (i === 1) {
        await until("light theme typography check", () => {
          const post = mainPost();
          const child = childReply();
          if (!post || !child) return false;
          assertNoGlyphOverlap(post, "light main post");
          assertNoGlyphOverlap(child, "light nested reply");
          return true;
        });
        await captureShot("linux-typography-light");
      }
    }
    await until("reader interactive after switching", () => !document.documentElement.classList.contains("lindo-theme-switching") && childReply());
  }

  async function checkCustomization() {
    button("我的", document.querySelector("aside")).click();
    const edit = await until("navigation order", () => document.querySelector('button[aria-label="主导航栏排序"]'));
    check(!document.body.innerText.includes("Connect 保级与成长"), "duplicate Connect 保级与成长 row should not render");
    const assetGroup = document.querySelector('[role="group"][aria-label="社区资产入口"]');
    const profileContainer = document.querySelector('[data-profile-container="1"]');
    check(assetGroup && profileContainer, "missing Profile asset quick row");
    const gr = assetGroup.getBoundingClientRect();
    const cr = profileContainer.getBoundingClientRect();
    check(gr.width >= cr.width - 48, `profile asset row crushed: ${gr.width.toFixed(1)}px < ${(cr.width - 48).toFixed(1)}px`);
    const assetBtns = ["profile-asset-connect", "profile-asset-credit", "profile-asset-cdk"].map(
      id => document.querySelector(`[data-testid="${id}"]`)
    );
    check(assetBtns.every(Boolean), "missing profile asset buttons");
    for (let i = 0; i < assetBtns.length; i++) {
      const btn = assetBtns[i];
      const br = btn.getBoundingClientRect();
      check(btn.scrollWidth <= btn.clientWidth + 1, `asset button overflow: ${btn.textContent.trim()}`);
      for (const child of btn.querySelectorAll("span, svg")) {
        const rr = child.getBoundingClientRect();
        check(rr.left >= br.left - 1.5 && rr.right <= br.right + 1.5,
          `asset child bleeds outside ${btn.textContent.trim()}`);
      }
      if (i > 0) {
        const prevR = assetBtns[i - 1].getBoundingClientRect();
        check(br.left >= prevR.right - 1.5, "adjacent asset buttons overlap");
      }
    }
    check(edit.textContent.includes("首页 · 发现 · 发布"), "missing navigation preview");
    edit.click();
    const publish = await until("publish sort row", () => document.querySelector('[data-nav-item="PUBLISH"] button'));
    publish.focus();
    publish.dispatchEvent(new KeyboardEvent("keydown", { key: "ArrowUp", bubbles: true, cancelable: true }));
    await until("saved navigation order", () => preferences.navOrder?.[1] === "PUBLISH");
    edit.click();
    await until("updated navigation preview", () => edit.textContent.includes("首页 · 发布 · 发现"));
  }

  async function checkSearch() {
    const openSearch = () => button("搜索", document.querySelector("aside")).click();
    openSearch();
    const dialog = await until("search dialog", () => document.querySelector('[role="dialog"][aria-label="全站搜索"]'));
    const term = dialog.querySelector("input");
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set.call(term, "Claude");
    term.dispatchEvent(new Event("input", {bubbles:true}));
    await new Promise(resolve => setTimeout(resolve, 450));
    check(searchPages.length === 0, "typing sent an unsubmitted search");
    button("搜索", dialog).click();
    (await until("load page 2", () => button("加载更多搜索结果", dialog))).click();
    const hit = await until("second page result", () => [...dialog.querySelectorAll("button")].find(el => el.textContent.includes("搜索命中 824")));
    hit.scrollIntoView({ block: "center" });
    const list = dialog.querySelector(".lindo-scroll");
    const offset = list.scrollTop;
    check(offset > 0, "test never scrolled beyond first results");
    const marker = '[title="已浏览"]';
    check(!dialog.querySelector(marker), "fresh search contains a read marker");
    hit.click();
    await until("opened matching post", () => document.body.innerText.includes("正文 824"));
    openSearch();
    await until("restored search dialog", () => dialog.getClientRects().length);
    check(dialog.querySelector("input").value === "Claude", "search term lost");
    check(Math.abs(list.scrollTop - offset) <= 1, "search scroll lost after reading");
    check(hit.querySelector(marker) && dialog.querySelectorAll(marker).length === 1, "expected only the opened result to be marked");
    check(searchPages.join(",") === "1,2", "unexpected page reads: " + searchPages);
    dialog.querySelector('[aria-label="清空搜索词"]').click();
    (await until("delete one history term", () => dialog.querySelector('[aria-label="删除搜索记录：Claude"]'))).click();
    await until("record removed", () => !dialog.querySelector('[aria-label="搜索记录"]'));
  }

  window.addEventListener("load", async () => {
    const report = result => window.webkit.messageHandlers.testResult.postMessage(JSON.stringify(result));
    try {
      await until("Linux bootstrap", () => document.documentElement.dataset.platform === "linux");
      await checkThemeAndFonts();
      await checkCustomization();
      await checkSearch();
      report({ ok: true, themeSaves, searchPages });
    } catch (error) {
      report({ ok: false, error: String(error), stack: error.stack });
    }
  });
})();
