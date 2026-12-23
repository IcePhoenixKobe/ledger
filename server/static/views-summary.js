(function (L) {
  const {
    esc,
    fmtInt,
    fmtSignedClass,
    fmtPctFromBp,
    parseStrictInt,
    api,
    toast,
    renderMonthHeader,
    ensureMonth,
  } = L;

  // --- REQ-WEB-04 (Part A): 月結 ---
  async function renderSummary(root, monthId) {
    const [month, { data: s }] = await Promise.all([
      ensureMonth(monthId),
      api(`/api/months/${encodeURIComponent(monthId)}/summary`),
    ]);

    root.innerHTML = `
      ${renderMonthHeader(month, "summary")}

      <section class="kpi-grid" aria-label="三餐與多存重點">
        <div class="kpi-card">
          <div class="kpi-label">收入合計</div>
          <div class="kpi-value">${fmtInt(s.income_total)}</div>
          <div class="kpi-sub">可分配：${fmtInt(s.allocatable)}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">三餐每日平均（${s.days_in_month} 天）</div>
          <div class="kpi-value">${esc(s.daily_meal_avg)}</div>
          <div class="kpi-sub">餐飲合計：${fmtInt(s.food_total)}</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">三餐每餐平均</div>
          <div class="kpi-value">${esc(s.per_meal_avg)}</div>
          <div class="kpi-sub">每日平均 ÷ 3（四捨五入至小數一位）</div>
        </div>
        <div class="kpi-card">
          <div class="kpi-label">多存</div>
          <div class="kpi-value ${fmtSignedClass(s.extra_savings)}">${fmtInt(s.extra_savings)}</div>
          <div class="kpi-sub">固定支出結餘 ${fmtInt(s.fixed_balance_total)} + 總餘 ${fmtInt(s.total_remainder)}</div>
        </div>
      </section>

      <div class="summary-grid-2">
        <section class="card">
          <div class="card-header">
            <h2 class="card-title">一、三餐</h2>
            <span class="card-meta">該月共 ${s.days_in_month} 天</span>
          </div>
          <div class="table-wrap">
            <table>
              <tbody>
                <tr>
                  <td>餐飲支出合計</td>
                  <td class="num"><strong>${fmtInt(s.food_total)}</strong></td>
                </tr>
                <tr>
                  <td>每日平均</td>
                  <td class="num"><strong>${esc(s.daily_meal_avg)}</strong></td>
                </tr>
                <tr>
                  <td>每餐平均</td>
                  <td class="num"><strong>${esc(s.per_meal_avg)}</strong></td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>

        <section class="card">
          <div class="card-header">
            <h2 class="card-title">四、多存</h2>
            <a class="btn btn-secondary btn-sm" href="#/months/${esc(month.id)}/settings">調整夢想基金與比例</a>
          </div>
          <div class="table-wrap">
            <table>
              <tbody>
                <tr>
                  <td>千元零頭</td>
                  <td class="num">${fmtInt(s.remainder)}</td>
                </tr>
                <tr>
                  <td>六罐結餘合計</td>
                  <td class="num ${fmtSignedClass(s.jar_balance_total)}">${fmtInt(s.jar_balance_total)}</td>
                </tr>
                <tr>
                  <td>總餘（零頭 + 六罐結餘）</td>
                  <td class="num ${fmtSignedClass(s.total_remainder)}"><strong>${fmtInt(s.total_remainder)}</strong></td>
                </tr>
                <tr>
                  <td>固定支出結餘合計</td>
                  <td class="num ${fmtSignedClass(s.fixed_balance_total)}">${fmtInt(s.fixed_balance_total)}</td>
                </tr>
              </tbody>
              <tfoot>
                <tr>
                  <td>多存（固定支出結餘 + 總餘）</td>
                  <td class="num ${fmtSignedClass(s.extra_savings)}">${fmtInt(s.extra_savings)}</td>
                </tr>
              </tfoot>
            </table>
          </div>
        </section>
      </div>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">二、收入與固定支出</h2>
          <a class="btn btn-secondary btn-sm" href="#/months/${esc(month.id)}/fixed-expenses">管理固定支出</a>
        </div>
        <div class="table-wrap">
          <table>
            <thead>
              <tr>
                <th>項目</th>
                <th class="num">預計金額</th>
                <th class="num">實際金額</th>
                <th class="num">結餘</th>
              </tr>
            </thead>
            <tbody>
              ${
                s.fixed_expenses.length === 0
                  ? `<tr><td colspan="4" class="muted">本月無固定支出項目</td></tr>`
                  : s.fixed_expenses
                      .map(
                        (f) => `
                    <tr>
                      <td>${esc(f.name)}</td>
                      <td class="num">${fmtInt(f.budget_amount)}</td>
                      <td class="num">${fmtInt(f.actual_amount)}</td>
                      <td class="num ${fmtSignedClass(f.balance)}">${fmtInt(f.balance)}</td>
                    </tr>
                  `
                      )
                      .join("")
              }
            </tbody>
            <tfoot>
              <tr>
                <td>固定支出合計</td>
                <td class="num">${fmtInt(s.fixed_budget_total)}</td>
                <td class="num">${fmtInt(s.fixed_actual_total)}</td>
                <td class="num ${fmtSignedClass(s.fixed_balance_total)}">${fmtInt(s.fixed_balance_total)}</td>
              </tr>
            </tfoot>
          </table>
        </div>
        <hr class="divider" />
        <div class="table-wrap">
          <table>
            <tbody>
              <tr>
                <td>收入合計</td>
                <td class="num"><strong>${fmtInt(s.income_total)}</strong></td>
              </tr>
              <tr>
                <td>可分配金額（收入 − 固定支出預計）</td>
                <td class="num ${fmtSignedClass(s.allocatable)}"><strong>${fmtInt(s.allocatable)}</strong></td>
              </tr>
              <tr>
                <td>千元取整（朝負無窮）</td>
                <td class="num">${fmtInt(s.floor_thousand)}</td>
              </tr>
              <tr>
                <td>千元零頭</td>
                <td class="num">${fmtInt(s.remainder)}</td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">三、六罐分配與結餘</h2>
          <span class="card-meta">夢想基金實際花費為手填值（目前：${fmtInt(s.dream_actual)}）</span>
        </div>
        <div class="table-wrap">
          <table>
            <thead>
              <tr>
                <th>罐子</th>
                <th class="num">比例</th>
                <th class="num">分配額</th>
                <th class="num">實際花費</th>
                <th class="num">結餘</th>
              </tr>
            </thead>
            <tbody>
              ${s.jars
                .map(
                  (j) => `
                <tr>
                  <td>
                    ${esc(j.name)}
                    ${j.actual_mode === "manual" ? `<span class="badge">手填</span>` : ""}
                  </td>
                  <td class="num">${esc(fmtPctFromBp(j.ratio_bp))}</td>
                  <td class="num">${fmtInt(j.allocated)}</td>
                  <td class="num">${fmtInt(j.actual)}</td>
                  <td class="num ${fmtSignedClass(j.balance)}">${fmtInt(j.balance)}</td>
                </tr>
              `
                )
                .join("")}
            </tbody>
            <tfoot>
              <tr>
                <td colspan="4">六罐結餘合計</td>
                <td class="num ${fmtSignedClass(s.jar_balance_total)}">${fmtInt(s.jar_balance_total)}</td>
              </tr>
            </tfoot>
          </table>
        </div>
      </section>

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">日常支出類別加總</h2>
          <span class="card-meta">共 9 類（含 0 元類別）｜日常支出合計：${fmtInt(s.expense_total)}</span>
        </div>
        <div class="table-wrap">
          <table>
            <thead>
              <tr>
                <th>類別</th>
                <th class="num">金額</th>
              </tr>
            </thead>
            <tbody>
              ${s.category_totals
                .map(
                  (c) => `
                <tr>
                  <td>${esc(c.name)}</td>
                  <td class="num ${c.total === 0 ? "muted" : ""}">${fmtInt(c.total)}</td>
                </tr>
              `
                )
                .join("")}
            </tbody>
            <tfoot>
              <tr>
                <td>日常支出合計</td>
                <td class="num">${fmtInt(s.expense_total)}</td>
              </tr>
            </tfoot>
          </table>
        </div>
      </section>
    `;
  }

  // --- REQ-WEB-04 (Part B): 該月設定（夢想基金與六罐比例） ---
  async function renderMonthSettings(root, monthId) {
    const month = await ensureMonth(monthId);
    const allocs = month.jar_allocations || [];

    root.innerHTML = `
      ${renderMonthHeader(month, "settings")}

      <section class="card">
        <div class="card-header">
          <h2 class="card-title">該月設定：夢想基金與六罐比例</h2>
          <span class="card-meta">僅影響本月，不會修改系統預設比例</span>
        </div>
        <div id="month-settings-error" class="alert alert-error" hidden></div>
        <form id="month-settings-form" novalidate>
          <div class="form-grid" style="margin-bottom: 18px;">
            <div class="field col-4">
              <label for="ms-dream-actual">夢想基金實際花費（整數元）</label>
              <input id="ms-dream-actual" class="input input-num" type="number" min="0" step="1" value="${esc(month.dream_actual)}" required />
            </div>
          </div>

          <div class="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>罐子</th>
                  <th class="num" style="width: 180px;">比例（%）</th>
                  <th class="num" style="width: 160px;">基點（bp）</th>
                </tr>
              </thead>
              <tbody>
                ${allocs
                  .map(
                    (a) => `
                  <tr>
                    <td>
                      <strong>${esc(a.jar_name)}</strong>
                      ${a.actual_mode === "manual" ? `<span class="badge">手填</span>` : ""}
                    </td>
                    <td class="num">
                      <input class="input input-sm input-num" type="number" min="0" max="100" step="0.01" data-pct-jar="${esc(a.jar_id)}" value="${Number(a.ratio_bp) / 100}" />
                    </td>
                    <td class="num">
                      <input class="input input-sm input-num" type="number" min="0" max="10000" step="1" data-bp-jar="${esc(a.jar_id)}" value="${esc(a.ratio_bp)}" />
                    </td>
                  </tr>
                `
                  )
                  .join("")}
              </tbody>
              <tfoot>
                <tr>
                  <td>比例總和（須為 100% / 10,000 基點）</td>
                  <td class="num" id="ms-sum-pct">100%</td>
                  <td class="num" id="ms-sum-bp">10,000</td>
                </tr>
              </tfoot>
            </table>
          </div>

          <div class="inline-bar" style="margin-top: 16px;">
            <a class="btn btn-secondary" href="#/months/${esc(month.id)}/summary">前往月結</a>
            <button type="submit" class="btn btn-primary" id="ms-save-btn">儲存本月設定</button>
          </div>
        </form>
      </section>
    `;

    const form = document.getElementById("month-settings-form");
    const errBox = document.getElementById("month-settings-error");
    const sumPctEl = document.getElementById("ms-sum-pct");
    const sumBpEl = document.getElementById("ms-sum-bp");
    const saveBtn = document.getElementById("ms-save-btn");

    function updateTotals() {
      let totalBp = 0;
      root.querySelectorAll("[data-bp-jar]").forEach((el) => {
        const v = parseStrictInt(el.value);
        if (v !== null) totalBp += v;
      });
      sumBpEl.textContent = fmtInt(totalBp);
      sumPctEl.textContent = fmtPctFromBp(totalBp);
      const valid = totalBp === 10000;
      sumBpEl.className = `num ${valid ? "pos" : "neg"}`;
      sumPctEl.className = `num ${valid ? "pos" : "neg"}`;
      return totalBp;
    }

    root.querySelectorAll("[data-pct-jar]").forEach((pctInput) => {
      const jarId = pctInput.getAttribute("data-pct-jar");
      const bpInput = root.querySelector(`[data-bp-jar="${jarId}"]`);
      pctInput.addEventListener("input", () => {
        const pct = Number(pctInput.value);
        if (Number.isFinite(pct)) {
          bpInput.value = String(Math.round(pct * 100));
        }
        updateTotals();
      });
      bpInput.addEventListener("input", () => {
        const bp = parseStrictInt(bpInput.value);
        if (bp !== null) {
          pctInput.value = String(bp / 100);
        }
        updateTotals();
      });
    });

    updateTotals();

    form.addEventListener("submit", async (e) => {
      e.preventDefault();
      errBox.hidden = true;
      const dream_actual = parseStrictInt(document.getElementById("ms-dream-actual").value);
      if (dream_actual === null || dream_actual < 0) {
        errBox.textContent = "夢想基金實際花費必須為大於或等於 0 的整數";
        errBox.hidden = false;
        return;
      }

      const jar_allocations = [];
      let totalBp = 0;
      for (const a of allocs) {
        const bp = parseStrictInt(root.querySelector(`[data-bp-jar="${a.jar_id}"]`).value);
        if (bp === null || bp < 0 || bp > 10000) {
          errBox.textContent = `${a.jar_name} 比例必須介於 0 至 10,000 基點之間`;
          errBox.hidden = false;
          return;
        }
        jar_allocations.push({ jar_id: a.jar_id, ratio_bp: bp });
        totalBp += bp;
      }
      if (totalBp !== 10000) {
        errBox.textContent = `六個罐子比例總和必須為 10,000 基點（100%），目前為 ${fmtInt(totalBp)}`;
        errBox.hidden = false;
        return;
      }

      saveBtn.disabled = true;
      try {
        await api(`/api/months/${encodeURIComponent(monthId)}`, {
          method: "PATCH",
          json: { dream_actual, jar_allocations },
        });
        toast("已儲存本月設定", "success");
        await renderMonthSettings(root, monthId);
      } catch (err) {
        errBox.textContent = err.message;
        errBox.hidden = false;
      } finally {
        saveBtn.disabled = false;
      }
    });
  }

  L.views = L.views || {};
  L.views.summary = renderSummary;
  L.views.monthSettings = renderMonthSettings;
})(window.Ledger);
