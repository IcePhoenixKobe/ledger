(function (L) {
  const { esc, fmtInt, fmtSignedClass, monthLabel, api, toast, openModal } = L;

  async function renderMonths(root) {
    const now = new Date();
    const defaultYear = now.getFullYear();
    const defaultMonth = now.getMonth() + 1;

    const { data: months } = await api("/api/months");

    root.innerHTML = `
      <div class="page-header">
        <div>
          <h1 class="page-title">月份清單</h1>
          <p class="page-subtitle">檢視各月份收入、日常支出、固定支出預計合計與多存，或建立新月份。</p>
        </div>
      </div>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">建立月份</h2>
          <span class="card-meta">新月份會自動複製上個月的固定支出（無上月則依啟用中範本建立）</span>
        </div>
        <div id="create-month-error" class="alert alert-error" hidden></div>
        <form id="create-month-form" class="form-grid" novalidate>
          <div class="field col-3">
            <label for="new-month-year">年份</label>
            <input id="new-month-year" class="input input-num" type="number" min="1900" max="2100" value="${defaultYear}" required />
          </div>
          <div class="field col-3">
            <label for="new-month-month">月份</label>
            <select id="new-month-month" class="input">
              ${Array.from({ length: 12 }, (_, i) => i + 1)
                .map(
                  (m) =>
                    `<option value="${m}" ${m === defaultMonth ? "selected" : ""}>${m} 月</option>`
                )
                .join("")}
            </select>
          </div>
          <div class="col-3">
            <button type="submit" class="btn btn-primary" id="create-month-submit">建立並進入</button>
          </div>
        </form>
      </section>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">已有月份</h2>
          <span class="card-meta">共 ${months.length} 個月份</span>
        </div>
        ${
          months.length === 0
            ? `<div class="empty-state">尚未建立任何月份，請在上方建立或前往 <a href="#/import">Excel 匯入</a>。</div>`
            : `
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>月份</th>
                  <th class="num">收入合計</th>
                  <th class="num">日常支出合計</th>
                  <th class="num">固定支出預計</th>
                  <th class="num">多存</th>
                  <th class="actions-cell">操作</th>
                </tr>
              </thead>
              <tbody>
                ${months
                  .map(
                    (m) => `
                  <tr>
                    <td>
                      <a href="#/months/${esc(m.id)}/expenses"><strong>${esc(monthLabel(m.year, m.month))}</strong></a>
                    </td>
                    <td class="num">${fmtInt(m.income_total)}</td>
                    <td class="num">${fmtInt(m.expense_total)}</td>
                    <td class="num">${fmtInt(m.fixed_budget_total)}</td>
                    <td class="num ${fmtSignedClass(m.extra_savings)}"><strong>${fmtInt(m.extra_savings)}</strong></td>
                    <td class="actions-cell month-links">
                      <a class="btn btn-secondary btn-sm" href="#/months/${esc(m.id)}/expenses">支出</a>
                      <a class="btn btn-secondary btn-sm" href="#/months/${esc(m.id)}/incomes">收入</a>
                      <a class="btn btn-secondary btn-sm" href="#/months/${esc(m.id)}/fixed-expenses">固定</a>
                      <a class="btn btn-secondary btn-sm" href="#/months/${esc(m.id)}/summary">月結</a>
                      <button type="button" class="btn btn-danger btn-sm" data-delete-month="${esc(m.id)}" data-month-label="${esc(monthLabel(m.year, m.month))}">刪除</button>
                    </td>
                  </tr>
                `
                  )
                  .join("")}
              </tbody>
            </table>
          </div>
        `
        }
      </section>
    `;

    const form = document.getElementById("create-month-form");
    const errBox = document.getElementById("create-month-error");
    const submitBtn = document.getElementById("create-month-submit");

    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      errBox.hidden = true;
      const year = Number(document.getElementById("new-month-year").value);
      const month = Number(document.getElementById("new-month-month").value);
      if (!Number.isInteger(year) || year < 1900 || year > 2100) {
        errBox.textContent = "年份必須介於 1900 到 2100 之間";
        errBox.hidden = false;
        return;
      }
      submitBtn.disabled = true;
      try {
        const { data, status } = await api("/api/months", {
          method: "POST",
          json: { year, month },
        });
        toast(
          status === 201
            ? `已建立 ${monthLabel(year, month)}`
            : `${monthLabel(year, month)} 已存在，已為您開啟`,
          "success"
        );
        window.location.hash = `#/months/${data.id}/expenses`;
      } catch (err) {
        errBox.textContent = err.message;
        errBox.hidden = false;
      } finally {
        submitBtn.disabled = false;
      }
    });

    root.querySelectorAll("[data-delete-month]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const id = btn.getAttribute("data-delete-month");
        const label = btn.getAttribute("data-month-label");
        openModal(
          "確認刪除月份",
          `
            <p>確定要刪除「<strong>${esc(label)}</strong>」以及該月所有日常支出、收入與固定支出嗎？</p>
            <p class="muted">此操作為軟刪除，可透過區網同步通知手機端。</p>
            <div id="del-month-error" class="alert alert-error" hidden></div>
            <div class="modal-actions">
              <button type="button" class="btn btn-secondary" data-cancel>取消</button>
              <button type="button" class="btn btn-danger" data-confirm>確認刪除</button>
            </div>
          `,
          (body, close) => {
            body.querySelector("[data-cancel]").addEventListener("click", close);
            const confirmBtn = body.querySelector("[data-confirm]");
            const errEl = body.querySelector("#del-month-error");
            confirmBtn.addEventListener("click", async () => {
              confirmBtn.disabled = true;
              try {
                await api(`/api/months/${encodeURIComponent(id)}`, { method: "DELETE" });
                close();
                toast(`已刪除 ${label}`, "success");
                if (L.state.currentMonth && L.state.currentMonth.id === id) {
                  L.state.currentMonth = null;
                }
                renderMonths(root);
              } catch (err) {
                errEl.textContent = err.message;
                errEl.hidden = false;
                confirmBtn.disabled = false;
              }
            });
          }
        );
      });
    });
  }

  L.views = L.views || {};
  L.views.months = renderMonths;
})(window.Ledger);
