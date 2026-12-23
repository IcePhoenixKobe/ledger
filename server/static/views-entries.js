(function (L) {
  const {
    esc,
    fmtInt,
    fmtSignedClass,
    monthBounds,
    defaultEntryDate,
    makeIdempotencyKey,
    parseStrictInt,
    api,
    toast,
    openModal,
    renderMonthHeader,
    getCategories,
    ensureMonth,
  } = L;

  // --- REQ-WEB-02: 日常支出 ---
  async function renderExpenses(root, monthId) {
    const [month, categories, { data: expenses }] = await Promise.all([
      ensureMonth(monthId),
      getCategories(),
      api(`/api/months/${encodeURIComponent(monthId)}/expenses`),
    ]);
    const catById = Object.fromEntries(categories.map((c) => [c.id, c]));
    const bounds = monthBounds(month.year, month.month);
    const defaultDate = defaultEntryDate(month.year, month.month, expenses, "spent_on");
    const totalAmount = expenses.reduce((sum, e) => sum + Number(e.amount || 0), 0);

    root.innerHTML = `
      ${renderMonthHeader(month, "expenses")}

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">快速新增日常支出</h2>
          <span class="card-meta">日期限定於 ${esc(bounds.min)} ～ ${esc(bounds.max)}；儲存後焦點回到項目方便連記</span>
        </div>
        <div id="expense-add-error" class="alert alert-error" hidden></div>
        <form id="expense-add-form" class="form-grid" novalidate>
          <div class="field col-3">
            <label for="exp-date">日期</label>
            <input id="exp-date" class="input" type="date" min="${esc(bounds.min)}" max="${esc(bounds.max)}" value="${esc(defaultDate)}" required />
          </div>
          <div class="field col-2">
            <label for="exp-category">類別</label>
            <select id="exp-category" class="input">
              ${categories
                .map((c) => `<option value="${esc(c.id)}">${esc(c.name)}</option>`)
                .join("")}
            </select>
          </div>
          <div class="field col-3">
            <label for="exp-title">項目</label>
            <input id="exp-title" class="input" type="text" placeholder="例如：早餐、車票" required />
          </div>
          <div class="field col-2">
            <label for="exp-amount">金額</label>
            <input id="exp-amount" class="input input-num" type="number" min="1" step="1" inputmode="numeric" placeholder="0" required />
          </div>
          <div class="col-2">
            <button type="submit" class="btn btn-primary" style="width: 100%;" id="exp-submit">新增</button>
          </div>
        </form>
      </section>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">日常支出明細</h2>
          <span class="card-meta">共 ${expenses.length} 筆｜合計 <strong>${fmtInt(totalAmount)}</strong> 元</span>
        </div>
        ${
          expenses.length === 0
            ? `<div class="empty-state">本月尚無日常支出紀錄。</div>`
            : `
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>日期</th>
                  <th>類別</th>
                  <th>項目</th>
                  <th class="num">金額</th>
                  <th class="actions-cell">操作</th>
                </tr>
              </thead>
              <tbody>
                ${expenses
                  .map(
                    (e) => `
                  <tr>
                    <td class="mono">${esc(e.spent_on)}</td>
                    <td><span class="badge">${esc((catById[e.category_id] && catById[e.category_id].name) || e.category_id)}</span></td>
                    <td>${esc(e.title)}</td>
                    <td class="num">${fmtInt(e.amount)}</td>
                    <td class="actions-cell">
                      <button type="button" class="btn btn-secondary btn-sm" data-edit-exp="${esc(e.id)}">編輯</button>
                      <button type="button" class="btn btn-danger btn-sm" data-del-exp="${esc(e.id)}">刪除</button>
                    </td>
                  </tr>
                `
                  )
                  .join("")}
              </tbody>
              <tfoot>
                <tr>
                  <td colspan="3">合計（${expenses.length} 筆）</td>
                  <td class="num">${fmtInt(totalAmount)}</td>
                  <td></td>
                </tr>
              </tfoot>
            </table>
          </div>
        `
        }
      </section>
    `;

    const form = document.getElementById("expense-add-form");
    const errBox = document.getElementById("expense-add-error");
    const submitBtn = document.getElementById("exp-submit");
    const titleInput = document.getElementById("exp-title");
    const amountInput = document.getElementById("exp-amount");
    const dateInput = document.getElementById("exp-date");
    const catSelect = document.getElementById("exp-category");

    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      errBox.hidden = true;
      const spent_on = dateInput.value.trim();
      const category_id = catSelect.value;
      const title = titleInput.value.trim();
      const amount = parseStrictInt(amountInput.value);

      if (!title) {
        errBox.textContent = "項目不可為空白";
        errBox.hidden = false;
        titleInput.focus();
        return;
      }
      if (amount === null || amount <= 0) {
        errBox.textContent = "金額必須為大於 0 的整數";
        errBox.hidden = false;
        amountInput.focus();
        return;
      }

      submitBtn.disabled = true;
      try {
        await api(`/api/months/${encodeURIComponent(monthId)}/expenses`, {
          method: "POST",
          headers: { "Idempotency-Key": makeIdempotencyKey() },
          json: { spent_on, category_id, title, amount },
        });
        toast(`已新增支出：${title} ${fmtInt(amount)}`, "success");
        const keepDate = spent_on;
        const keepCategory = category_id;
        await renderExpenses(root, monthId);
        const nextDate = document.getElementById("exp-date");
        const nextCat = document.getElementById("exp-category");
        const nextTitle = document.getElementById("exp-title");
        if (nextDate) nextDate.value = keepDate;
        if (nextCat) nextCat.value = keepCategory;
        if (nextTitle) nextTitle.focus();
      } catch (err) {
        errBox.textContent = err.message;
        errBox.hidden = false;
      } finally {
        submitBtn.disabled = false;
      }
    });

    const expById = Object.fromEntries(expenses.map((e) => [e.id, e]));

    root.querySelectorAll("[data-edit-exp]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const entry = expById[btn.getAttribute("data-edit-exp")];
        if (!entry) return;
        openModal(
          "編輯日常支出",
          `
            <div id="edit-exp-error" class="alert alert-error" hidden></div>
            <form id="edit-exp-form" class="form-grid" novalidate>
              <div class="field col-6">
                <label for="edit-exp-date">日期</label>
                <input id="edit-exp-date" class="input" type="date" min="${esc(bounds.min)}" max="${esc(bounds.max)}" value="${esc(entry.spent_on)}" required />
              </div>
              <div class="field col-6">
                <label for="edit-exp-cat">類別</label>
                <select id="edit-exp-cat" class="input">
                  ${categories
                    .map(
                      (c) =>
                        `<option value="${esc(c.id)}" ${c.id === entry.category_id ? "selected" : ""}>${esc(c.name)}</option>`
                    )
                    .join("")}
                </select>
              </div>
              <div class="field col-12">
                <label for="edit-exp-title">項目</label>
                <input id="edit-exp-title" class="input" type="text" value="${esc(entry.title)}" required />
              </div>
              <div class="field col-12">
                <label for="edit-exp-amount">金額</label>
                <input id="edit-exp-amount" class="input input-num" type="number" min="1" step="1" value="${esc(entry.amount)}" required />
              </div>
              <div class="col-12 modal-actions">
                <button type="button" class="btn btn-secondary" data-cancel>取消</button>
                <button type="submit" class="btn btn-primary" data-save>儲存變更</button>
              </div>
            </form>
          `,
          (body, close) => {
            body.querySelector("[data-cancel]").addEventListener("click", close);
            const errEl = body.querySelector("#edit-exp-error");
            const saveBtn = body.querySelector("[data-save]");
            body.querySelector("#edit-exp-form").addEventListener("submit", async (e) => {
              e.preventDefault();
              errEl.hidden = true;
              const spent_on = body.querySelector("#edit-exp-date").value.trim();
              const category_id = body.querySelector("#edit-exp-cat").value;
              const title = body.querySelector("#edit-exp-title").value.trim();
              const amount = parseStrictInt(body.querySelector("#edit-exp-amount").value);
              if (!title) {
                errEl.textContent = "項目不可為空白";
                errEl.hidden = false;
                return;
              }
              if (amount === null || amount <= 0) {
                errEl.textContent = "金額必須為大於 0 的整數";
                errEl.hidden = false;
                return;
              }
              saveBtn.disabled = true;
              try {
                await api(`/api/expenses/${encodeURIComponent(entry.id)}`, {
                  method: "PATCH",
                  json: { spent_on, category_id, title, amount },
                });
                close();
                toast("已更新日常支出", "success");
                await renderExpenses(root, monthId);
              } catch (err) {
                errEl.textContent = err.message;
                errEl.hidden = false;
                saveBtn.disabled = false;
              }
            });
          }
        );
      });
    });

    root.querySelectorAll("[data-del-exp]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const entry = expById[btn.getAttribute("data-del-exp")];
        if (!entry) return;
        openModal(
          "確認刪除支出",
          `
            <p>確定要刪除「<strong>${esc(entry.spent_on)} ${esc(entry.title)}（${fmtInt(entry.amount)} 元）</strong>」嗎？</p>
            <div id="del-exp-error" class="alert alert-error" hidden></div>
            <div class="modal-actions">
              <button type="button" class="btn btn-secondary" data-cancel>取消</button>
              <button type="button" class="btn btn-danger" data-confirm>確認刪除</button>
            </div>
          `,
          (body, close) => {
            body.querySelector("[data-cancel]").addEventListener("click", close);
            const confirmBtn = body.querySelector("[data-confirm]");
            const errEl = body.querySelector("#del-exp-error");
            confirmBtn.addEventListener("click", async () => {
              confirmBtn.disabled = true;
              try {
                await api(`/api/expenses/${encodeURIComponent(entry.id)}`, { method: "DELETE" });
                close();
                toast("已刪除支出", "success");
                await renderExpenses(root, monthId);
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

  // --- REQ-WEB-03 (Part A): 收入 ---
  async function renderIncomes(root, monthId) {
    const [month, { data: incomes }] = await Promise.all([
      ensureMonth(monthId),
      api(`/api/months/${encodeURIComponent(monthId)}/incomes`),
    ]);
    const bounds = monthBounds(month.year, month.month);
    const defaultDate = defaultEntryDate(month.year, month.month, incomes, "received_on");
    const totalAmount = incomes.reduce((sum, i) => sum + Number(i.amount || 0), 0);

    root.innerHTML = `
      ${renderMonthHeader(month, "incomes")}

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">新增收入</h2>
          <span class="card-meta">日期限定於 ${esc(bounds.min)} ～ ${esc(bounds.max)}</span>
        </div>
        <div id="income-add-error" class="alert alert-error" hidden></div>
        <form id="income-add-form" class="form-grid" novalidate>
          <div class="field col-3">
            <label for="inc-date">日期</label>
            <input id="inc-date" class="input" type="date" min="${esc(bounds.min)}" max="${esc(bounds.max)}" value="${esc(defaultDate)}" required />
          </div>
          <div class="field col-4">
            <label for="inc-title">項目</label>
            <input id="inc-title" class="input" type="text" placeholder="例如：薪資、補助、投資入帳" required />
          </div>
          <div class="field col-3">
            <label for="inc-amount">金額</label>
            <input id="inc-amount" class="input input-num" type="number" min="1" step="1" inputmode="numeric" placeholder="0" required />
          </div>
          <div class="col-2">
            <button type="submit" class="btn btn-primary" style="width: 100%;" id="inc-submit">新增</button>
          </div>
        </form>
      </section>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">收入明細</h2>
          <span class="card-meta">共 ${incomes.length} 筆｜合計 <strong>${fmtInt(totalAmount)}</strong> 元</span>
        </div>
        ${
          incomes.length === 0
            ? `<div class="empty-state">本月尚無收入紀錄。</div>`
            : `
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>日期</th>
                  <th>項目</th>
                  <th class="num">金額</th>
                  <th class="actions-cell">操作</th>
                </tr>
              </thead>
              <tbody>
                ${incomes
                  .map(
                    (i) => `
                  <tr>
                    <td class="mono">${esc(i.received_on)}</td>
                    <td>${esc(i.title)}</td>
                    <td class="num">${fmtInt(i.amount)}</td>
                    <td class="actions-cell">
                      <button type="button" class="btn btn-secondary btn-sm" data-edit-inc="${esc(i.id)}">編輯</button>
                      <button type="button" class="btn btn-danger btn-sm" data-del-inc="${esc(i.id)}">刪除</button>
                    </td>
                  </tr>
                `
                  )
                  .join("")}
              </tbody>
              <tfoot>
                <tr>
                  <td colspan="2">合計（${incomes.length} 筆）</td>
                  <td class="num">${fmtInt(totalAmount)}</td>
                  <td></td>
                </tr>
              </tfoot>
            </table>
          </div>
        `
        }
      </section>
    `;

    const form = document.getElementById("income-add-form");
    const errBox = document.getElementById("income-add-error");
    const submitBtn = document.getElementById("inc-submit");

    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      errBox.hidden = true;
      const received_on = document.getElementById("inc-date").value.trim();
      const title = document.getElementById("inc-title").value.trim();
      const amount = parseStrictInt(document.getElementById("inc-amount").value);
      if (!title) {
        errBox.textContent = "項目不可為空白";
        errBox.hidden = false;
        document.getElementById("inc-title").focus();
        return;
      }
      if (amount === null || amount <= 0) {
        errBox.textContent = "金額必須為大於 0 的整數";
        errBox.hidden = false;
        document.getElementById("inc-amount").focus();
        return;
      }
      submitBtn.disabled = true;
      try {
        await api(`/api/months/${encodeURIComponent(monthId)}/incomes`, {
          method: "POST",
          headers: { "Idempotency-Key": makeIdempotencyKey() },
          json: { received_on, title, amount },
        });
        toast(`已新增收入：${title} ${fmtInt(amount)}`, "success");
        await renderIncomes(root, monthId);
        const nextTitle = document.getElementById("inc-title");
        if (nextTitle) nextTitle.focus();
      } catch (err) {
        errBox.textContent = err.message;
        errBox.hidden = false;
      } finally {
        submitBtn.disabled = false;
      }
    });

    const incById = Object.fromEntries(incomes.map((i) => [i.id, i]));

    root.querySelectorAll("[data-edit-inc]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const entry = incById[btn.getAttribute("data-edit-inc")];
        if (!entry) return;
        openModal(
          "編輯收入",
          `
            <div id="edit-inc-error" class="alert alert-error" hidden></div>
            <form id="edit-inc-form" class="form-grid" novalidate>
              <div class="field col-12">
                <label for="edit-inc-date">日期</label>
                <input id="edit-inc-date" class="input" type="date" min="${esc(bounds.min)}" max="${esc(bounds.max)}" value="${esc(entry.received_on)}" required />
              </div>
              <div class="field col-12">
                <label for="edit-inc-title">項目</label>
                <input id="edit-inc-title" class="input" type="text" value="${esc(entry.title)}" required />
              </div>
              <div class="field col-12">
                <label for="edit-inc-amount">金額</label>
                <input id="edit-inc-amount" class="input input-num" type="number" min="1" step="1" value="${esc(entry.amount)}" required />
              </div>
              <div class="col-12 modal-actions">
                <button type="button" class="btn btn-secondary" data-cancel>取消</button>
                <button type="submit" class="btn btn-primary" data-save>儲存變更</button>
              </div>
            </form>
          `,
          (body, close) => {
            body.querySelector("[data-cancel]").addEventListener("click", close);
            const errEl = body.querySelector("#edit-inc-error");
            const saveBtn = body.querySelector("[data-save]");
            body.querySelector("#edit-inc-form").addEventListener("submit", async (e) => {
              e.preventDefault();
              errEl.hidden = true;
              const received_on = body.querySelector("#edit-inc-date").value.trim();
              const title = body.querySelector("#edit-inc-title").value.trim();
              const amount = parseStrictInt(body.querySelector("#edit-inc-amount").value);
              if (!title) {
                errEl.textContent = "項目不可為空白";
                errEl.hidden = false;
                return;
              }
              if (amount === null || amount <= 0) {
                errEl.textContent = "金額必須為大於 0 的整數";
                errEl.hidden = false;
                return;
              }
              saveBtn.disabled = true;
              try {
                await api(`/api/incomes/${encodeURIComponent(entry.id)}`, {
                  method: "PATCH",
                  json: { received_on, title, amount },
                });
                close();
                toast("已更新收入", "success");
                await renderIncomes(root, monthId);
              } catch (err) {
                errEl.textContent = err.message;
                errEl.hidden = false;
                saveBtn.disabled = false;
              }
            });
          }
        );
      });
    });

    root.querySelectorAll("[data-del-inc]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const entry = incById[btn.getAttribute("data-del-inc")];
        if (!entry) return;
        openModal(
          "確認刪除收入",
          `
            <p>確定要刪除「<strong>${esc(entry.received_on)} ${esc(entry.title)}（${fmtInt(entry.amount)} 元）</strong>」嗎？</p>
            <div id="del-inc-error" class="alert alert-error" hidden></div>
            <div class="modal-actions">
              <button type="button" class="btn btn-secondary" data-cancel>取消</button>
              <button type="button" class="btn btn-danger" data-confirm>確認刪除</button>
            </div>
          `,
          (body, close) => {
            body.querySelector("[data-cancel]").addEventListener("click", close);
            const confirmBtn = body.querySelector("[data-confirm]");
            const errEl = body.querySelector("#del-inc-error");
            confirmBtn.addEventListener("click", async () => {
              confirmBtn.disabled = true;
              try {
                await api(`/api/incomes/${encodeURIComponent(entry.id)}`, { method: "DELETE" });
                close();
                toast("已刪除收入", "success");
                await renderIncomes(root, monthId);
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

  // --- REQ-WEB-03 (Part B): 固定支出 ---
  async function renderFixedExpenses(root, monthId) {
    const [month, { data: items }] = await Promise.all([
      ensureMonth(monthId),
      api(`/api/months/${encodeURIComponent(monthId)}/fixed-expenses`),
    ]);

    const budgetTotal = items.reduce((s, x) => s + Number(x.budget_amount || 0), 0);
    const actualTotal = items.reduce((s, x) => s + Number(x.actual_amount || 0), 0);
    const balanceTotal = budgetTotal - actualTotal;

    root.innerHTML = `
      ${renderMonthHeader(month, "fixed-expenses")}

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">新增該月固定支出</h2>
          <span class="card-meta">僅新增於本月，不會修改範本或其他月份</span>
        </div>
        <div id="fixed-add-error" class="alert alert-error" hidden></div>
        <form id="fixed-add-form" class="form-grid" novalidate>
          <div class="field col-4">
            <label for="fx-name">名稱</label>
            <input id="fx-name" class="input" type="text" placeholder="例如：孝親費、保險" required />
          </div>
          <div class="field col-3">
            <label for="fx-budget">預計金額</label>
            <input id="fx-budget" class="input input-num" type="number" min="0" step="1" value="0" required />
          </div>
          <div class="field col-3">
            <label for="fx-actual">實際金額（選填）</label>
            <input id="fx-actual" class="input input-num" type="number" min="0" step="1" placeholder="預設同預計金額" />
          </div>
          <div class="col-2">
            <button type="submit" class="btn btn-primary" style="width: 100%;" id="fx-submit">新增</button>
          </div>
        </form>
      </section>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">該月固定支出項目</h2>
          <span class="card-meta">結餘 = 預計金額 − 實際金額</span>
        </div>
        ${
          items.length === 0
            ? `<div class="empty-state">本月尚無固定支出項目。</div>`
            : `
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th style="width: 72px;">排序</th>
                  <th>名稱</th>
                  <th class="num">預計金額</th>
                  <th class="num">實際金額</th>
                  <th class="num">結餘</th>
                  <th class="actions-cell">操作</th>
                </tr>
              </thead>
              <tbody>
                ${items
                  .map((item, idx) => {
                    const bal = Number(item.budget_amount) - Number(item.actual_amount);
                    return `
                  <tr>
                    <td class="num">${esc(item.sort_order)}</td>
                    <td><strong>${esc(item.name)}</strong></td>
                    <td class="num">${fmtInt(item.budget_amount)}</td>
                    <td class="num">${fmtInt(item.actual_amount)}</td>
                    <td class="num ${fmtSignedClass(bal)}">${fmtInt(bal)}</td>
                    <td class="actions-cell">
                      <button type="button" class="btn btn-ghost btn-sm" data-move-fx="${esc(item.id)}" data-dir="-1" ${idx === 0 ? "disabled" : ""} title="上移">↑</button>
                      <button type="button" class="btn btn-ghost btn-sm" data-move-fx="${esc(item.id)}" data-dir="1" ${idx === items.length - 1 ? "disabled" : ""} title="下移">↓</button>
                      <button type="button" class="btn btn-secondary btn-sm" data-edit-fx="${esc(item.id)}">編輯</button>
                      <button type="button" class="btn btn-danger btn-sm" data-del-fx="${esc(item.id)}">刪除</button>
                    </td>
                  </tr>
                `;
                  })
                  .join("")}
              </tbody>
              <tfoot>
                <tr>
                  <td colspan="2">合計（${items.length} 項）</td>
                  <td class="num">${fmtInt(budgetTotal)}</td>
                  <td class="num">${fmtInt(actualTotal)}</td>
                  <td class="num ${fmtSignedClass(balanceTotal)}">${fmtInt(balanceTotal)}</td>
                  <td></td>
                </tr>
              </tfoot>
            </table>
          </div>
        `
        }
      </section>
    `;

    const addForm = document.getElementById("fixed-add-form");
    const errBox = document.getElementById("fixed-add-error");
    const submitBtn = document.getElementById("fx-submit");

    addForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      errBox.hidden = true;
      const name = document.getElementById("fx-name").value.trim();
      const budget_amount = parseStrictInt(document.getElementById("fx-budget").value);
      const actualRaw = document.getElementById("fx-actual").value.trim();
      const actual_amount = actualRaw === "" ? null : parseStrictInt(actualRaw);
      if (!name) {
        errBox.textContent = "名稱不可為空白";
        errBox.hidden = false;
        return;
      }
      if (budget_amount === null || budget_amount < 0) {
        errBox.textContent = "預計金額必須為大於或等於 0 的整數";
        errBox.hidden = false;
        return;
      }
      if (actualRaw !== "" && (actual_amount === null || actual_amount < 0)) {
        errBox.textContent = "實際金額必須為大於或等於 0 的整數";
        errBox.hidden = false;
        return;
      }
      const payload = { name, budget_amount };
      if (actual_amount !== null) payload.actual_amount = actual_amount;

      submitBtn.disabled = true;
      try {
        await api(`/api/months/${encodeURIComponent(monthId)}/fixed-expenses`, {
          method: "POST",
          json: payload,
        });
        toast(`已新增固定支出：${name}`, "success");
        await renderFixedExpenses(root, monthId);
      } catch (err) {
        errBox.textContent = err.message;
        errBox.hidden = false;
      } finally {
        submitBtn.disabled = false;
      }
    });

    const fxById = Object.fromEntries(items.map((x) => [x.id, x]));

    root.querySelectorAll("[data-move-fx]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const id = btn.getAttribute("data-move-fx");
        const dir = Number(btn.getAttribute("data-dir"));
        const idx = items.findIndex((x) => x.id === id);
        const targetIdx = idx + dir;
        if (idx < 0 || targetIdx < 0 || targetIdx >= items.length) return;
        const a = items[idx];
        const b = items[targetIdx];
        const orderA = a.sort_order === b.sort_order ? idx + 1 : a.sort_order;
        const orderB = a.sort_order === b.sort_order ? targetIdx + 1 : b.sort_order;
        try {
          await Promise.all([
            api(`/api/fixed-expenses/${encodeURIComponent(a.id)}`, {
              method: "PATCH",
              json: { sort_order: orderB },
            }),
            api(`/api/fixed-expenses/${encodeURIComponent(b.id)}`, {
              method: "PATCH",
              json: { sort_order: orderA },
            }),
          ]);
          await renderFixedExpenses(root, monthId);
        } catch (err) {
          toast(err.message, "error");
        }
      });
    });

    root.querySelectorAll("[data-edit-fx]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const item = fxById[btn.getAttribute("data-edit-fx")];
        if (!item) return;
        openModal(
          "編輯固定支出",
          `
            <div id="edit-fx-error" class="alert alert-error" hidden></div>
            <form id="edit-fx-form" class="form-grid" novalidate>
              <div class="field col-8">
                <label for="edit-fx-name">名稱</label>
                <input id="edit-fx-name" class="input" type="text" value="${esc(item.name)}" required />
              </div>
              <div class="field col-4">
                <label for="edit-fx-sort">排序</label>
                <input id="edit-fx-sort" class="input input-num" type="number" step="1" value="${esc(item.sort_order)}" required />
              </div>
              <div class="field col-6">
                <label for="edit-fx-budget">預計金額</label>
                <input id="edit-fx-budget" class="input input-num" type="number" min="0" step="1" value="${esc(item.budget_amount)}" required />
              </div>
              <div class="field col-6">
                <label for="edit-fx-actual">實際金額</label>
                <input id="edit-fx-actual" class="input input-num" type="number" min="0" step="1" value="${esc(item.actual_amount)}" required />
              </div>
              <div class="col-12 modal-actions">
                <button type="button" class="btn btn-secondary" data-cancel>取消</button>
                <button type="submit" class="btn btn-primary" data-save>儲存變更</button>
              </div>
            </form>
          `,
          (body, close) => {
            body.querySelector("[data-cancel]").addEventListener("click", close);
            const errEl = body.querySelector("#edit-fx-error");
            const saveBtn = body.querySelector("[data-save]");
            body.querySelector("#edit-fx-form").addEventListener("submit", async (e) => {
              e.preventDefault();
              errEl.hidden = true;
              const name = body.querySelector("#edit-fx-name").value.trim();
              const sort_order = parseStrictInt(body.querySelector("#edit-fx-sort").value);
              const budget_amount = parseStrictInt(body.querySelector("#edit-fx-budget").value);
              const actual_amount = parseStrictInt(body.querySelector("#edit-fx-actual").value);
              if (!name) {
                errEl.textContent = "名稱不可為空白";
                errEl.hidden = false;
                return;
              }
              if (sort_order === null || budget_amount === null || budget_amount < 0 || actual_amount === null || actual_amount < 0) {
                errEl.textContent = "排序必須為整數，金額必須為大於或等於 0 的整數";
                errEl.hidden = false;
                return;
              }
              saveBtn.disabled = true;
              try {
                await api(`/api/fixed-expenses/${encodeURIComponent(item.id)}`, {
                  method: "PATCH",
                  json: { name, sort_order, budget_amount, actual_amount },
                });
                close();
                toast("已更新固定支出", "success");
                await renderFixedExpenses(root, monthId);
              } catch (err) {
                errEl.textContent = err.message;
                errEl.hidden = false;
                saveBtn.disabled = false;
              }
            });
          }
        );
      });
    });

    root.querySelectorAll("[data-del-fx]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const item = fxById[btn.getAttribute("data-del-fx")];
        if (!item) return;
        openModal(
          "確認刪除固定支出",
          `
            <p>確定要從本月刪除「<strong>${esc(item.name)}</strong>」嗎？不會影響範本或其他月份。</p>
            <div id="del-fx-error" class="alert alert-error" hidden></div>
            <div class="modal-actions">
              <button type="button" class="btn btn-secondary" data-cancel>取消</button>
              <button type="button" class="btn btn-danger" data-confirm>確認刪除</button>
            </div>
          `,
          (body, close) => {
            body.querySelector("[data-cancel]").addEventListener("click", close);
            const confirmBtn = body.querySelector("[data-confirm]");
            const errEl = body.querySelector("#del-fx-error");
            confirmBtn.addEventListener("click", async () => {
              confirmBtn.disabled = true;
              try {
                await api(`/api/fixed-expenses/${encodeURIComponent(item.id)}`, { method: "DELETE" });
                close();
                toast(`已刪除固定支出：${item.name}`, "success");
                await renderFixedExpenses(root, monthId);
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
  L.views.expenses = renderExpenses;
  L.views.incomes = renderIncomes;
  L.views.fixedExpenses = renderFixedExpenses;
})(window.Ledger);
