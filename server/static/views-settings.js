(function (L) {
  const {
    esc,
    fmtInt,
    fmtPctFromBp,
    parseStrictInt,
    api,
    toast,
    openModal,
    copyText,
  } = L;

  // --- REQ-WEB-05: 固定支出範本與六罐預設比例 ---
  async function renderSettings(root) {
    const [{ data: jars }, { data: templates }] = await Promise.all([
      api("/api/jars"),
      api("/api/fixed-expense-templates"),
    ]);

    root.innerHTML = `
      <div class="page-header">
        <div>
          <h1 class="page-title">範本與預設比例</h1>
          <p class="page-subtitle">維護新月份自動帶入的固定支出範本與六罐預設分配比例。</p>
        </div>
      </div>

      <div class="alert alert-info">
        提示：若手機端亦有修改六罐預設比例或固定支出範本，區網同步時<strong>以手機端的資料為準</strong>。
      </div>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">六罐預設比例</h2>
          <span class="card-meta">總和須為 100%（10,000 基點）</span>
        </div>
        <div id="default-jars-error" class="alert alert-error" hidden></div>
        <form id="default-jars-form" novalidate>
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>罐子</th>
                  <th class="num" style="width: 180px;">預設比例（%）</th>
                  <th class="num" style="width: 160px;">基點（bp）</th>
                </tr>
              </thead>
              <tbody>
                ${jars
                  .map(
                    (j) => `
                  <tr>
                    <td>
                      <strong>${esc(j.name)}</strong>
                      ${j.actual_mode === "manual" ? `<span class="badge">手填</span>` : ""}
                    </td>
                    <td class="num">
                      <input class="input input-sm input-num" type="number" min="0" max="100" step="0.01" data-jpct="${esc(j.id)}" value="${Number(j.default_ratio_bp) / 100}" />
                    </td>
                    <td class="num">
                      <input class="input input-sm input-num" type="number" min="0" max="10000" step="1" data-jbp="${esc(j.id)}" value="${esc(j.default_ratio_bp)}" />
                    </td>
                  </tr>
                `
                  )
                  .join("")}
              </tbody>
              <tfoot>
                <tr>
                  <td>比例總和</td>
                  <td class="num" id="dj-sum-pct">100%</td>
                  <td class="num" id="dj-sum-bp">10,000</td>
                </tr>
              </tfoot>
            </table>
          </div>
          <div style="margin-top: 14px; text-align: right;">
            <button type="submit" class="btn btn-primary" id="dj-save-btn">儲存預設比例</button>
          </div>
        </form>
      </section>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">新增固定支出範本</h2>
          <span class="card-meta">停用後的範本不會帶入之後新建的月份，已建立月份不受影響</span>
        </div>
        <div id="tpl-add-error" class="alert alert-error" hidden></div>
        <form id="tpl-add-form" class="form-grid" novalidate>
          <div class="field col-4">
            <label for="tpl-name">名稱</label>
            <input id="tpl-name" class="input" type="text" placeholder="例如：房租、孝親費" required />
          </div>
          <div class="field col-3">
            <label for="tpl-budget">預設預計金額</label>
            <input id="tpl-budget" class="input input-num" type="number" min="0" step="1" value="0" required />
          </div>
          <div class="field col-3">
            <label for="tpl-order">排序（選填）</label>
            <input id="tpl-order" class="input input-num" type="number" step="1" placeholder="自動遞增" />
          </div>
          <div class="col-2">
            <button type="submit" class="btn btn-primary" style="width: 100%;" id="tpl-add-btn">新增範本</button>
          </div>
        </form>
      </section>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">固定支出範本清單</h2>
          <span class="card-meta">共 ${templates.length} 項</span>
        </div>
        ${
          templates.length === 0
            ? `<div class="empty-state">尚無固定支出範本。</div>`
            : `
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th style="width: 72px;">排序</th>
                  <th>名稱</th>
                  <th class="num">預設預計金額</th>
                  <th>狀態</th>
                  <th class="actions-cell">操作</th>
                </tr>
              </thead>
              <tbody>
                ${templates
                  .map(
                    (t) => `
                  <tr>
                    <td class="num">${esc(t.sort_order)}</td>
                    <td><strong>${esc(t.name)}</strong></td>
                    <td class="num">${fmtInt(t.default_budget)}</td>
                    <td>
                      ${
                        t.active
                          ? `<span class="badge badge-active">啟用中</span>`
                          : `<span class="badge badge-inactive">已停用</span>`
                      }
                    </td>
                    <td class="actions-cell">
                      <button type="button" class="btn btn-secondary btn-sm" data-toggle-tpl="${esc(t.id)}">${t.active ? "停用" : "啟用"}</button>
                      <button type="button" class="btn btn-secondary btn-sm" data-edit-tpl="${esc(t.id)}">編輯</button>
                      <button type="button" class="btn btn-danger btn-sm" data-del-tpl="${esc(t.id)}">刪除</button>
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

    // Default jars logic
    const djForm = document.getElementById("default-jars-form");
    const djErr = document.getElementById("default-jars-error");
    const djSumPct = document.getElementById("dj-sum-pct");
    const djSumBp = document.getElementById("dj-sum-bp");
    const djSave = document.getElementById("dj-save-btn");

    function updateJarSum() {
      let total = 0;
      root.querySelectorAll("[data-jbp]").forEach((el) => {
        const v = parseStrictInt(el.value);
        if (v !== null) total += v;
      });
      djSumBp.textContent = fmtInt(total);
      djSumPct.textContent = fmtPctFromBp(total);
      const ok = total === 10000;
      djSumBp.className = `num ${ok ? "pos" : "neg"}`;
      djSumPct.className = `num ${ok ? "pos" : "neg"}`;
      return total;
    }

    root.querySelectorAll("[data-jpct]").forEach((pctInput) => {
      const id = pctInput.getAttribute("data-jpct");
      const bpInput = root.querySelector(`[data-jbp="${id}"]`);
      pctInput.addEventListener("input", () => {
        const pct = Number(pctInput.value);
        if (Number.isFinite(pct)) bpInput.value = String(Math.round(pct * 100));
        updateJarSum();
      });
      bpInput.addEventListener("input", () => {
        const bp = parseStrictInt(bpInput.value);
        if (bp !== null) pctInput.value = String(bp / 100);
        updateJarSum();
      });
    });
    updateJarSum();

    djForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      djErr.hidden = true;
      const payloadJars = [];
      let total = 0;
      for (const j of jars) {
        const bp = parseStrictInt(root.querySelector(`[data-jbp="${j.id}"]`).value);
        if (bp === null || bp < 0 || bp > 10000) {
          djErr.textContent = `${j.name} 比例必須介於 0 至 10,000 基點之間`;
          djErr.hidden = false;
          return;
        }
        payloadJars.push({ id: j.id, default_ratio_bp: bp });
        total += bp;
      }
      if (total !== 10000) {
        djErr.textContent = `六個罐子預設比例總和必須為 10,000 基點（100%），目前為 ${fmtInt(total)}`;
        djErr.hidden = false;
        return;
      }
      djSave.disabled = true;
      try {
        await api("/api/jars", { method: "PUT", json: { jars: payloadJars } });
        toast("已更新六罐預設比例", "success");
        await renderSettings(root);
      } catch (err) {
        djErr.textContent = err.message;
        djErr.hidden = false;
      } finally {
        djSave.disabled = false;
      }
    });

    // Add template
    const tplForm = document.getElementById("tpl-add-form");
    const tplErr = document.getElementById("tpl-add-error");
    const tplAddBtn = document.getElementById("tpl-add-btn");
    tplForm.addEventListener("submit", async (e) => {
      e.preventDefault();
      tplErr.hidden = true;
      const name = document.getElementById("tpl-name").value.trim();
      const default_budget = parseStrictInt(document.getElementById("tpl-budget").value);
      const orderRaw = document.getElementById("tpl-order").value.trim();
      const sort_order = orderRaw === "" ? null : parseStrictInt(orderRaw);
      if (!name) {
        tplErr.textContent = "範本名稱不可為空白";
        tplErr.hidden = false;
        return;
      }
      if (default_budget === null || default_budget < 0) {
        tplErr.textContent = "預設預計金額必須為大於或等於 0 的整數";
        tplErr.hidden = false;
        return;
      }
      if (orderRaw !== "" && sort_order === null) {
        tplErr.textContent = "排序必須為整數";
        tplErr.hidden = false;
        return;
      }
      const payload = { name, default_budget, active: 1 };
      if (sort_order !== null) payload.sort_order = sort_order;
      tplAddBtn.disabled = true;
      try {
        await api("/api/fixed-expense-templates", { method: "POST", json: payload });
        toast(`已新增範本：${name}`, "success");
        await renderSettings(root);
      } catch (err) {
        tplErr.textContent = err.message;
        tplErr.hidden = false;
      } finally {
        tplAddBtn.disabled = false;
      }
    });

    const tplById = Object.fromEntries(templates.map((t) => [t.id, t]));

    root.querySelectorAll("[data-toggle-tpl]").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const tpl = tplById[btn.getAttribute("data-toggle-tpl")];
        if (!tpl) return;
        try {
          await api(`/api/fixed-expense-templates/${encodeURIComponent(tpl.id)}`, {
            method: "PATCH",
            json: { active: tpl.active ? 0 : 1 },
          });
          toast(tpl.active ? `已停用「${tpl.name}」` : `已啟用「${tpl.name}」`, "success");
          await renderSettings(root);
        } catch (err) {
          toast(err.message, "error");
        }
      });
    });

    root.querySelectorAll("[data-edit-tpl]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const tpl = tplById[btn.getAttribute("data-edit-tpl")];
        if (!tpl) return;
        openModal(
          "編輯固定支出範本",
          `
            <div id="edit-tpl-error" class="alert alert-error" hidden></div>
            <form id="edit-tpl-form" class="form-grid" novalidate>
              <div class="field col-8">
                <label for="edit-tpl-name">名稱</label>
                <input id="edit-tpl-name" class="input" type="text" value="${esc(tpl.name)}" required />
              </div>
              <div class="field col-4">
                <label for="edit-tpl-sort">排序</label>
                <input id="edit-tpl-sort" class="input input-num" type="number" step="1" value="${esc(tpl.sort_order)}" required />
              </div>
              <div class="field col-12">
                <label for="edit-tpl-budget">預設預計金額</label>
                <input id="edit-tpl-budget" class="input input-num" type="number" min="0" step="1" value="${esc(tpl.default_budget)}" required />
              </div>
              <div class="col-12">
                <label class="checkbox-row">
                  <input id="edit-tpl-active" type="checkbox" ${tpl.active ? "checked" : ""} />
                  <span>啟用此範本（新建月份自動帶入）</span>
                </label>
              </div>
              <div class="col-12 modal-actions">
                <button type="button" class="btn btn-secondary" data-cancel>取消</button>
                <button type="submit" class="btn btn-primary" data-save>儲存變更</button>
              </div>
            </form>
          `,
          (body, close) => {
            body.querySelector("[data-cancel]").addEventListener("click", close);
            const errEl = body.querySelector("#edit-tpl-error");
            const saveBtn = body.querySelector("[data-save]");
            body.querySelector("#edit-tpl-form").addEventListener("submit", async (e) => {
              e.preventDefault();
              errEl.hidden = true;
              const name = body.querySelector("#edit-tpl-name").value.trim();
              const sort_order = parseStrictInt(body.querySelector("#edit-tpl-sort").value);
              const default_budget = parseStrictInt(body.querySelector("#edit-tpl-budget").value);
              const active = body.querySelector("#edit-tpl-active").checked ? 1 : 0;
              if (!name) {
                errEl.textContent = "名稱不可為空白";
                errEl.hidden = false;
                return;
              }
              if (sort_order === null || default_budget === null || default_budget < 0) {
                errEl.textContent = "排序須為整數，預設金額須大於或等於 0";
                errEl.hidden = false;
                return;
              }
              saveBtn.disabled = true;
              try {
                await api(`/api/fixed-expense-templates/${encodeURIComponent(tpl.id)}`, {
                  method: "PATCH",
                  json: { name, sort_order, default_budget, active },
                });
                close();
                toast("已更新範本", "success");
                await renderSettings(root);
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

    root.querySelectorAll("[data-del-tpl]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const tpl = tplById[btn.getAttribute("data-del-tpl")];
        if (!tpl) return;
        openModal(
          "確認刪除範本",
          `
            <p>確定要刪除範本「<strong>${esc(tpl.name)}</strong>」嗎？已建立的月份不會受影響。</p>
            <div id="del-tpl-error" class="alert alert-error" hidden></div>
            <div class="modal-actions">
              <button type="button" class="btn btn-secondary" data-cancel>取消</button>
              <button type="button" class="btn btn-danger" data-confirm>確認刪除</button>
            </div>
          `,
          (body, close) => {
            body.querySelector("[data-cancel]").addEventListener("click", close);
            const confirmBtn = body.querySelector("[data-confirm]");
            const errEl = body.querySelector("#del-tpl-error");
            confirmBtn.addEventListener("click", async () => {
              confirmBtn.disabled = true;
              try {
                await api(`/api/fixed-expense-templates/${encodeURIComponent(tpl.id)}`, { method: "DELETE" });
                close();
                toast(`已刪除範本：${tpl.name}`, "success");
                await renderSettings(root);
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

  // --- REQ-WEB-06: Excel 匯入預覽與確認 ---
  async function renderImport(root) {
    root.innerHTML = `
      <div class="page-header">
        <div>
          <h1 class="page-title">Excel 匯入</h1>
          <p class="page-subtitle">選擇 <code>YYYYMM.xlsx</code> 檔案後，先執行預覽確認，再決定是否正式寫入。</p>
        </div>
      </div>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">步驟 1：選擇檔案並預覽</h2>
          <span class="card-meta">支援「支出項目」與「收入項目」工作表（可單表匯入）</span>
        </div>
        <div id="import-error" class="alert alert-error" hidden></div>
        <div id="import-success" class="alert alert-success" hidden></div>
        <form id="import-form" class="form-grid" novalidate>
          <div class="field col-6">
            <label for="import-file">Excel 檔案（.xlsx）</label>
            <input id="import-file" class="input" type="file" accept=".xlsx" required />
          </div>
          <div class="field col-6" style="justify-content: center;">
            <label class="checkbox-row">
              <input id="import-replace" type="checkbox" />
              <span>覆蓋該月既有日常收支（保留固定支出、夢想基金與六罐比例）</span>
            </label>
          </div>
          <div class="col-12 btn-row">
            <button type="submit" class="btn btn-primary" id="preview-btn">預覽匯入</button>
            <button type="button" class="btn btn-secondary" id="confirm-import-btn" disabled>確認寫入</button>
          </div>
        </form>
      </section>

      <div id="import-preview-container"></div>
    `;

    const fileInput = document.getElementById("import-file");
    const replaceInput = document.getElementById("import-replace");
    const previewBtn = document.getElementById("preview-btn");
    const confirmBtn = document.getElementById("confirm-import-btn");
    const errBox = document.getElementById("import-error");
    const okBox = document.getElementById("import-success");
    const previewContainer = document.getElementById("import-preview-container");

    let currentPreview = null;

    function resetPreview() {
      currentPreview = null;
      confirmBtn.disabled = true;
      previewContainer.innerHTML = "";
    }

    fileInput.addEventListener("change", () => {
      errBox.hidden = true;
      okBox.hidden = true;
      resetPreview();
    });
    replaceInput.addEventListener("change", () => {
      errBox.hidden = true;
      okBox.hidden = true;
      resetPreview();
    });

    function reasonLabel(reason) {
      if (reason === "blank") return "空白列";
      if (reason === "subtotal") return "小計／合計列";
      if (reason === "duplicate") return "重複資料列";
      return reason;
    }

    function renderPreview(data) {
      const sourceText = data.month_source === "filename" ? "檔名解析" : "第一筆有效日期";
      const warningHtml =
        data.month_exists && data.has_existing_entries
          ? data.replace
            ? `<div class="alert alert-warning">注意：<strong>${esc(data.resolved_month)}</strong> 已存在且有收支紀錄。確認寫入後，將先<strong>軟刪除該月既有日常收支</strong>再匯入新資料（保留固定支出、夢想基金與六罐比例）。</div>`
            : `<div class="alert alert-warning">注意：<strong>${esc(data.resolved_month)}</strong> 已存在且有收支紀錄。目前為「不覆蓋」模式，系統將自動略過重複列（預計略過 ${fmtInt(data.skipped_duplicate_count)} 筆重複資料）。</div>`
          : "";

      const skippedHtml =
        data.skipped_rows && data.skipped_rows.length > 0
          ? `
          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>工作表</th>
                  <th class="num">列號</th>
                  <th>略過原因</th>
                </tr>
              </thead>
              <tbody>
                ${data.skipped_rows
                  .map(
                    (r) => `
                  <tr>
                    <td>${esc(r.sheet)}</td>
                    <td class="num">${esc(r.row)}</td>
                    <td>${esc(reasonLabel(r.reason))}</td>
                  </tr>
                `
                  )
                  .join("")}
              </tbody>
            </table>
          </div>
        `
          : `<p class="muted" style="margin: 0;">無略過列。</p>`;

      const sampleExpHtml =
        data.sample_expenses && data.sample_expenses.length > 0
          ? `
          <div class="table-wrap">
            <table>
              <thead>
                <tr><th>日期</th><th>類別</th><th>項目</th><th class="num">金額</th></tr>
              </thead>
              <tbody>
                ${data.sample_expenses
                  .map(
                    (e) => `
                  <tr>
                    <td class="mono">${esc(e.spent_on)}</td>
                    <td><span class="badge">${esc(e.category_name)}</span></td>
                    <td>${esc(e.title)}</td>
                    <td class="num">${fmtInt(e.amount)}</td>
                  </tr>
                `
                  )
                  .join("")}
              </tbody>
            </table>
          </div>
        `
          : `<p class="muted" style="margin: 0;">無可顯示的支出樣本。</p>`;

      const sampleIncHtml =
        data.sample_incomes && data.sample_incomes.length > 0
          ? `
          <div class="table-wrap">
            <table>
              <thead>
                <tr><th>日期</th><th>項目</th><th class="num">金額</th></tr>
              </thead>
              <tbody>
                ${data.sample_incomes
                  .map(
                    (i) => `
                  <tr>
                    <td class="mono">${esc(i.received_on)}</td>
                    <td>${esc(i.title)}</td>
                    <td class="num">${fmtInt(i.amount)}</td>
                  </tr>
                `
                  )
                  .join("")}
              </tbody>
            </table>
          </div>
        `
          : `<p class="muted" style="margin: 0;">無可顯示的收入樣本。</p>`;

      previewContainer.innerHTML = `
        <section class="card" style="display: flex; flex-direction: column; gap: 14px;">
          <div class="card-header" style="margin-bottom: 0;">
            <h2 class="card-title">步驟 2：匯入預覽（尚未寫入資料庫）</h2>
            <span class="badge badge-active">目標月份：${esc(data.resolved_month)}（${esc(sourceText)}）</span>
          </div>
          ${warningHtml}
          <div class="kpi-grid">
            <div class="kpi-card">
              <div class="kpi-label">將匯入支出</div>
              <div class="kpi-value">${fmtInt(data.expense_count)} 筆</div>
              <div class="kpi-sub">合計 ${fmtInt(data.expense_total)} 元</div>
            </div>
            <div class="kpi-card">
              <div class="kpi-label">將匯入收入</div>
              <div class="kpi-value">${fmtInt(data.income_count)} 筆</div>
              <div class="kpi-sub">合計 ${fmtInt(data.income_total)} 元</div>
            </div>
            <div class="kpi-card">
              <div class="kpi-label">重複略過</div>
              <div class="kpi-value">${fmtInt(data.skipped_duplicate_count || 0)} 筆</div>
              <div class="kpi-sub">非覆蓋模式下自動去重</div>
            </div>
            <div class="kpi-card">
              <div class="kpi-label">略過列總數</div>
              <div class="kpi-value">${fmtInt((data.skipped_rows || []).length)} 列</div>
              <div class="kpi-sub">含空白列、小計列與重複列</div>
            </div>
          </div>

          <div class="summary-grid-2">
            <div>
              <h3 class="card-title" style="margin-bottom: 8px;">支出樣本（前 5 筆）</h3>
              ${sampleExpHtml}
            </div>
            <div>
              <h3 class="card-title" style="margin-bottom: 8px;">收入樣本（前 5 筆）</h3>
              ${sampleIncHtml}
            </div>
          </div>

          <div>
            <h3 class="card-title" style="margin-bottom: 8px;">略過列清單</h3>
            ${skippedHtml}
          </div>
        </section>
      `;
    }

    document.getElementById("import-form").addEventListener("submit", async (e) => {
      e.preventDefault();
      errBox.hidden = true;
      okBox.hidden = true;
      resetPreview();

      const file = fileInput.files && fileInput.files[0];
      if (!file) {
        errBox.textContent = "請先選擇一份 .xlsx 檔案";
        errBox.hidden = false;
        return;
      }

      const fd = new FormData();
      fd.append("file", file);
      const replace = replaceInput.checked ? "true" : "false";

      previewBtn.disabled = true;
      try {
        const { data } = await api(`/api/import/xlsx?dry_run=true&replace=${replace}`, {
          method: "POST",
          body: fd,
        });
        currentPreview = data;
        renderPreview(data);
        confirmBtn.disabled = false;
        toast("預覽完成，請確認無誤後點擊「確認寫入」", "success");
      } catch (err) {
        errBox.textContent = err.message;
        errBox.hidden = false;
      } finally {
        previewBtn.disabled = false;
      }
    });

    confirmBtn.addEventListener("click", async () => {
      if (!currentPreview) return;
      const file = fileInput.files && fileInput.files[0];
      if (!file) return;
      errBox.hidden = true;
      okBox.hidden = true;

      const fd = new FormData();
      fd.append("file", file);
      const replace = replaceInput.checked ? "true" : "false";

      confirmBtn.disabled = true;
      previewBtn.disabled = true;
      try {
        const { data } = await api(`/api/import/xlsx?dry_run=false&replace=${replace}`, {
          method: "POST",
          body: fd,
        });
        okBox.innerHTML = `
          匯入完成！目標月份 <strong>${esc(data.resolved_month)}</strong>：
          新增支出 ${fmtInt(data.expense_count)} 筆（${fmtInt(data.expense_total)} 元）、
          收入 ${fmtInt(data.income_count)} 筆（${fmtInt(data.income_total)} 元），
          略過重複 ${fmtInt(data.skipped_duplicate_count || 0)} 筆。
          <a href="#/months/${esc(data.month_id)}/expenses" style="margin-left: 8px; font-weight: 700;">前往該月 →</a>
        `;
        okBox.hidden = false;
        resetPreview();
        toast(`已正式匯入 ${data.resolved_month}`, "success");
      } catch (err) {
        errBox.textContent = err.message;
        errBox.hidden = false;
        confirmBtn.disabled = false;
      } finally {
        previewBtn.disabled = false;
      }
    });
  }

  // --- REQ-WEB-07: 系統資訊 ---
  async function renderSystem(root) {
    const [{ data: info }, { data: health }] = await Promise.all([
      api("/api/system-info"),
      api("/api/health"),
    ]);
    const lanUrl = `http://${info.lan_ip}:${info.port}`;

    root.innerHTML = `
      <div class="page-header">
        <div>
          <h1 class="page-title">系統資訊</h1>
          <p class="page-subtitle">供 Android 手機於區網連線設定與配對同步使用。</p>
        </div>
      </div>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">區網連線與配對資訊</h2>
          <span class="badge ${health.status === "ok" ? "badge-active" : "badge-inactive"}">
            ${health.status === "ok" ? "服務正常" : "狀態異常"}
          </span>
        </div>

        <div class="kv-list">
          <div class="kv-key">本機區網 IP</div>
          <div class="kv-val">
            <span class="mono"><strong>${esc(info.lan_ip)}</strong></span>
            <button type="button" class="btn btn-secondary btn-sm" id="copy-ip-btn">複製 IP</button>
          </div>

          <div class="kv-key">埠號（Port）</div>
          <div class="kv-val"><span class="mono">${esc(info.port)}</span></div>

          <div class="kv-key">區網伺服器網址</div>
          <div class="kv-val">
            <span class="mono">${esc(lanUrl)}</span>
            <button type="button" class="btn btn-secondary btn-sm" id="copy-url-btn">複製網址</button>
          </div>

          <div class="kv-key">mDNS 服務類型</div>
          <div class="kv-val"><span class="mono">${esc(info.service_type)}</span></div>

          <div class="kv-key">6 位數配對碼</div>
          <div class="kv-val">
            <span class="pairing-code">${esc(info.pairing_token)}</span>
            <button type="button" class="btn btn-secondary btn-sm" id="copy-token-btn">複製配對碼</button>
          </div>
        </div>
      </section>

      <div class="alert alert-info">
        請在 Android App 的「設定 → 區網連線設定」輸入上述位址與 6 位數配對碼（或使用「搜尋區網 Server」自動探索 <code>${esc(info.service_type)}</code>）。
      </div>
    `;

    document.getElementById("copy-ip-btn").addEventListener("click", () => copyText(info.lan_ip, "已複製 IP"));
    document.getElementById("copy-url-btn").addEventListener("click", () => copyText(lanUrl, "已複製網址"));
    document.getElementById("copy-token-btn").addEventListener("click", () => copyText(info.pairing_token, "已複製配對碼"));
  }

  L.views = L.views || {};
  L.views.settings = renderSettings;
  L.views.import = renderImport;
  L.views.system = renderSystem;
})(window.Ledger);
