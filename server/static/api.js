window.Ledger = window.Ledger || {};

(function (L) {
  function esc(value) {
    if (value === null || value === undefined) return "";
    return String(value)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  function fmtInt(value) {
    const n = Number(value || 0);
    return n.toLocaleString("en-US", { maximumFractionDigits: 0 });
  }

  function fmtSignedClass(value) {
    const n = Number(value || 0);
    if (n < 0) return "neg";
    if (n > 0) return "pos";
    return "";
  }

  function fmtPctFromBp(bp) {
    const pct = Number(bp || 0) / 100;
    return Number.isInteger(pct) ? `${pct}%` : `${pct.toFixed(2).replace(/\.?0+$/, "")}%`;
  }

  function pad2(n) {
    return String(n).padStart(2, "0");
  }

  function monthLabel(year, month) {
    return `${year} 年 ${pad2(month)} 月`;
  }

  function monthBounds(year, month) {
    const lastDay = new Date(year, month, 0).getDate();
    return {
      min: `${year}-${pad2(month)}-01`,
      max: `${year}-${pad2(month)}-${pad2(lastDay)}`,
    };
  }

  function todayIsoLocal() {
    const now = new Date();
    return `${now.getFullYear()}-${pad2(now.getMonth() + 1)}-${pad2(now.getDate())}`;
  }

  function defaultEntryDate(year, month, entries, dateField) {
    if (entries && entries.length > 0) {
      let maxDate = entries[0][dateField];
      for (const item of entries) {
        if (item[dateField] > maxDate) maxDate = item[dateField];
      }
      if (maxDate) return maxDate;
    }
    const today = todayIsoLocal();
    const prefix = `${year}-${pad2(month)}-`;
    if (today.startsWith(prefix)) return today;
    return `${prefix}01`;
  }

  function makeIdempotencyKey() {
    if (window.crypto && typeof window.crypto.randomUUID === "function") {
      return window.crypto.randomUUID();
    }
    return `web-${Date.now()}-${Math.random().toString(16).slice(2)}`;
  }

  function parseStrictInt(raw) {
    const trimmed = String(raw ?? "").replace(/,/g, "").trim();
    if (!/^-?\d+$/.test(trimmed)) return null;
    const n = Number(trimmed);
    if (!Number.isSafeInteger(n)) return null;
    return n;
  }

  function toast(message, kind = "info") {
    const container = document.getElementById("toast-container");
    if (!container) return;
    const el = document.createElement("div");
    el.className = `toast ${kind}`;
    el.textContent = message;
    container.appendChild(el);
    window.setTimeout(() => {
      el.remove();
    }, 3200);
  }

  async function api(path, options = {}) {
    const headers = Object.assign({}, options.headers || {});
    const fetchOpts = Object.assign({}, options, { headers });

    if (options.json !== undefined) {
      headers["Content-Type"] = "application/json";
      fetchOpts.body = JSON.stringify(options.json);
      delete fetchOpts.json;
    }

    const res = await fetch(path, fetchOpts);
    const contentType = res.headers.get("content-type") || "";
    const data = contentType.includes("application/json") ? await res.json() : null;

    if (!res.ok) {
      const msg = (data && (data.error || data.detail)) || `請求失敗（HTTP ${res.status}）`;
      const err = new Error(msg);
      err.status = res.status;
      err.data = data;
      throw err;
    }
    return { data, status: res.status };
  }

  function openModal(title, html, onMount) {
    const backdrop = document.getElementById("modal-backdrop");
    const titleEl = document.getElementById("modal-title");
    const bodyEl = document.getElementById("modal-body");
    titleEl.textContent = title;
    bodyEl.innerHTML = html;
    backdrop.hidden = false;
    if (typeof onMount === "function") onMount(bodyEl, closeModal);
  }

  function closeModal() {
    const backdrop = document.getElementById("modal-backdrop");
    const bodyEl = document.getElementById("modal-body");
    backdrop.hidden = true;
    bodyEl.innerHTML = "";
  }

  function initModalEvents() {
    const backdrop = document.getElementById("modal-backdrop");
    const closeBtn = document.getElementById("modal-close-btn");
    closeBtn.addEventListener("click", closeModal);
    backdrop.addEventListener("click", (e) => {
      if (e.target === backdrop) closeModal();
    });
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape" && !backdrop.hidden) closeModal();
    });
  }

  async function copyText(text, label = "已複製") {
    try {
      await navigator.clipboard.writeText(text);
      toast(`${label}：${text}`, "success");
    } catch (_err) {
      const input = document.createElement("textarea");
      input.value = text;
      document.body.appendChild(input);
      input.select();
      document.execCommand("copy");
      input.remove();
      toast(`${label}：${text}`, "success");
    }
  }

  function renderMonthHeader(month, activeTab) {
    const tabs = [
      { key: "expenses", label: "日常支出", href: `#/months/${month.id}/expenses` },
      { key: "incomes", label: "收入", href: `#/months/${month.id}/incomes` },
      { key: "fixed-expenses", label: "固定支出", href: `#/months/${month.id}/fixed-expenses` },
      { key: "summary", label: "月結", href: `#/months/${month.id}/summary` },
      { key: "settings", label: "該月設定", href: `#/months/${month.id}/settings` },
    ];
    return `
      <div class="page-header">
        <div>
          <h1 class="page-title">${esc(monthLabel(month.year, month.month))}</h1>
          <p class="page-subtitle">
            <a href="#/months">← 返回月份清單</a>
          </p>
        </div>
      </div>
      <nav class="month-tabs" aria-label="月份分頁">
        ${tabs
          .map(
            (t) =>
              `<a href="${t.href}" class="month-tab ${t.key === activeTab ? "active" : ""}">${esc(t.label)}</a>`
          )
          .join("")}
      </nav>
    `;
  }

  L.state = {
    categories: null,
    currentMonth: null,
  };

  async function getCategories() {
    if (!L.state.categories) {
      const { data } = await api("/api/categories");
      L.state.categories = data;
    }
    return L.state.categories;
  }

  async function ensureMonth(monthId) {
    const { data } = await api(`/api/months/${encodeURIComponent(monthId)}`);
    L.state.currentMonth = data;
    return data;
  }

  L.esc = esc;
  L.fmtInt = fmtInt;
  L.fmtSignedClass = fmtSignedClass;
  L.fmtPctFromBp = fmtPctFromBp;
  L.pad2 = pad2;
  L.monthLabel = monthLabel;
  L.monthBounds = monthBounds;
  L.defaultEntryDate = defaultEntryDate;
  L.makeIdempotencyKey = makeIdempotencyKey;
  L.parseStrictInt = parseStrictInt;
  L.toast = toast;
  L.api = api;
  L.openModal = openModal;
  L.closeModal = closeModal;
  L.initModalEvents = initModalEvents;
  L.copyText = copyText;
  L.renderMonthHeader = renderMonthHeader;
  L.getCategories = getCategories;
  L.ensureMonth = ensureMonth;
})(window.Ledger);
