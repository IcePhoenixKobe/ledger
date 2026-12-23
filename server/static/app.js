(function (L) {
  const { esc, monthLabel, api, initModalEvents } = L;

  function updateSidebarNav(activeTop, monthId, activeMonthTab) {
    document.querySelectorAll("[data-nav]").forEach((el) => {
      el.classList.toggle("active", el.getAttribute("data-nav") === activeTop);
    });

    const monthNav = document.getElementById("month-nav");
    const monthLabelEl = document.getElementById("month-nav-label");
    const mobileMonthLinks = document.getElementById("mobile-month-links");

    if (monthId) {
      const m = L.state.currentMonth;
      const label = m && m.id === monthId ? monthLabel(m.year, m.month) : "目前月份";
      monthLabelEl.textContent = label;
      monthNav.hidden = false;

      monthNav.querySelectorAll("[data-month-nav]").forEach((el) => {
        const key = el.getAttribute("data-month-nav");
        el.href = `#/months/${monthId}/${key}`;
        el.classList.toggle("active", key === activeMonthTab);
      });

      const items = [
        { key: "expenses", label: "日常支出" },
        { key: "incomes", label: "收入" },
        { key: "fixed-expenses", label: "固定支出" },
        { key: "summary", label: "月結" },
        { key: "settings", label: "該月設定" },
      ];
      mobileMonthLinks.hidden = false;
      mobileMonthLinks.innerHTML = `
        <hr class="divider" />
        <div class="nav-label">${esc(label)}</div>
        ${items
          .map(
            (i) =>
              `<a href="#/months/${esc(monthId)}/${i.key}" class="nav-link ${i.key === activeMonthTab ? "active" : ""}">${esc(i.label)}</a>`
          )
          .join("")}
      `;
    } else {
      monthNav.hidden = true;
      mobileMonthLinks.hidden = true;
      mobileMonthLinks.innerHTML = "";
    }
  }

  function parseRoute(hash) {
    const clean = (hash || "#/months").replace(/^#/, "").split("?")[0];
    if (clean === "" || clean === "/" || clean === "/months") {
      return { page: "months" };
    }
    if (clean === "/settings") {
      return { page: "settings" };
    }
    if (clean === "/import") {
      return { page: "import" };
    }
    if (clean === "/system") {
      return { page: "system" };
    }
    const m = clean.match(/^\/months\/([^/]+)\/(expenses|incomes|fixed-expenses|summary|settings)$/);
    if (m) {
      return { page: "month", monthId: decodeURIComponent(m[1]), tab: m[2] };
    }
    const mOnly = clean.match(/^\/months\/([^/]+)$/);
    if (mOnly) {
      return { page: "month", monthId: decodeURIComponent(mOnly[1]), tab: "expenses" };
    }
    return { page: "months" };
  }

  async function renderRoute() {
    const root = document.getElementById("app");
    const route = parseRoute(window.location.hash);

    // Close mobile drawer on navigation
    const drawer = document.getElementById("mobile-nav-drawer");
    const menuBtn = document.getElementById("mobile-menu-btn");
    if (drawer && !drawer.hidden) {
      drawer.hidden = true;
      menuBtn.setAttribute("aria-expanded", "false");
    }

    root.innerHTML = `<div class="card muted">載入中…</div>`;

    try {
      if (route.page === "months") {
        updateSidebarNav("months", null, null);
        await L.views.months(root);
      } else if (route.page === "settings") {
        updateSidebarNav("settings", null, null);
        await L.views.settings(root);
      } else if (route.page === "import") {
        updateSidebarNav("import", null, null);
        await L.views.import(root);
      } else if (route.page === "system") {
        updateSidebarNav("system", null, null);
        await L.views.system(root);
      } else if (route.page === "month") {
        if (route.tab === "expenses") {
          await L.views.expenses(root, route.monthId);
        } else if (route.tab === "incomes") {
          await L.views.incomes(root, route.monthId);
        } else if (route.tab === "fixed-expenses") {
          await L.views.fixedExpenses(root, route.monthId);
        } else if (route.tab === "summary") {
          await L.views.summary(root, route.monthId);
        } else if (route.tab === "settings") {
          await L.views.monthSettings(root, route.monthId);
        }
        updateSidebarNav(null, route.monthId, route.tab);
      }
    } catch (err) {
      root.innerHTML = `
        <div class="alert alert-error">
          <strong>載入失敗：</strong>${esc(err.message)}
        </div>
        <div>
          <a href="#/months" class="btn btn-secondary">返回月份清單</a>
        </div>
      `;
    }
  }

  async function checkServerHealth() {
    const dot = document.getElementById("server-status-dot");
    const text = document.getElementById("server-status-text");
    try {
      await api("/api/health");
      dot.className = "status-dot ok";
      text.textContent = "Server 連線正常";
    } catch (_err) {
      dot.className = "status-dot err";
      text.textContent = "Server 無法連線";
    }
  }

  function initMobileMenu() {
    const btn = document.getElementById("mobile-menu-btn");
    const drawer = document.getElementById("mobile-nav-drawer");
    btn.addEventListener("click", () => {
      const nextHidden = !drawer.hidden;
      drawer.hidden = nextHidden;
      btn.setAttribute("aria-expanded", String(!nextHidden));
    });
  }

  function boot() {
    initModalEvents();
    initMobileMenu();
    checkServerHealth();
    window.addEventListener("hashchange", renderRoute);
    if (!window.location.hash) {
      window.location.hash = "#/months";
    } else {
      renderRoute();
    }
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", boot);
  } else {
    boot();
  }
})(window.Ledger);
