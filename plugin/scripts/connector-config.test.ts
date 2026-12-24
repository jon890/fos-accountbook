import { expect, test } from "bun:test";
import { lstatSync, readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { createServer } from "../src/server.ts";
import { toolDefinitions } from "../src/tools.ts";

const read = (name: string) => JSON.parse(readFileSync(join(import.meta.dir, "..", name), "utf8"));
const connector = read("connector.json");
const mcp = read(".mcp.json");

test("schema 2 정책은 실제 MCP 도구를 빠짐없이 선언하고 미선언 도구를 거절한다", () => {
  expect(connector.schema).toBe(2);
  expect(connector.default_tool_policy).toBe("deny");
  expect(Object.keys(connector.tools).sort()).toEqual(Object.keys(toolDefinitions).sort());
});

test("확인 도구와 선택지 도구는 승인 없는 READ 정책이다", () => {
  const tools = [
    connector.verify.tool,
    ...connector.fields.flatMap((field: { options?: { tool: string } }) =>
      field.options ? [field.options.tool] : [],
    ),
  ];
  for (const name of tools) {
    expect(connector.tools[name]).toMatchObject({ risk: "READ", approval: "none" });
  }
});

test("조회와 미리보기는 READ, 등록과 수정은 required 로 선언한 WRITE다", () => {
  const readTools = [
    "list_families",
    "list_categories",
    "list_payment_methods",
    "list_expenses",
    "list_incomes",
    "get_expense",
    "get_income",
    "preview_screenshot_import",
    "preview_card_transactions",
    "list_recurring_expenses",
    "list_recurring_incomes",
    "get_budget_summary",
    "get_monthly_goals",
    "get_goal_progress",
    "get_budget_total_as_of",
    "get_briefing_lines",
  ];
  const writeTools = [
    "create_expense",
    "create_income",
    "update_expense",
    "update_income",
    "submit_screenshot_import",
    "submit_card_transactions",
    "update_recurring_expense",
    "update_recurring_income",
    "confirm_recurring_expense",
  ];

  for (const name of readTools) {
    expect(connector.tools[name]).toMatchObject({ risk: "READ", approval: "none" });
  }

  for (const name of writeTools) {
    expect(connector.tools[name]).toMatchObject({ risk: "WRITE", approval: "required" });
  }
});

test("월 목표는 상시 허락 없는 required 와 앞 카드 닫기를 선언하고 브리핑 줄과 말일 리뷰를 선언한다", () => {
  const goal = connector.tools.update_monthly_goals;
  expect(goal).toMatchObject({ risk: "WRITE", approval: "required", outbound: false, grant: false });
  expect(goal).not.toHaveProperty("conversation_grant");
  expect(goal.pending).toBe("replace");
  expect(connector.briefing).toEqual({ tool: "get_briefing_lines" });
  expect(connector.tools[connector.briefing.tool]).toMatchObject({ risk: "READ", approval: "none" });
  expect(connector.errors.ACCOUNTBOOK_GOAL_CHANGED).toEqual({ category: "invalid_input", recovery: "recheck" });
  expect(connector.scheduled_tasks).toEqual([{
    id: "month-end-review", title: "말일 지출 리뷰", cron: "0 20 L * *",
    skill: "accountbook-api", instruction: expect.stringContaining("월말 리뷰 절차"),
  }]);
  const skill = readFileSync(join(import.meta.dir, "../skills/accountbook-api/SKILL.md"), "utf8");
  const review = readFileSync(join(import.meta.dir, "../skills/accountbook-api/references/month-end-review.md"), "utf8");
  expect(skill).toContain("references/month-end-review.md");
  expect(review).toContain("연결에서 가족을 골라 주세요");
  expect(review).toContain("같은 가족·달의 `get_monthly_goals`를 다시 호출");
  expect(review).toContain("다시 확인받는다");
});

test("카드 내역 등록은 사람이 있는 실행에서만 부르고 미리 허락해 둘 수 없다", () => {
  expect(connector.tools.submit_card_transactions).toMatchObject({
    risk: "WRITE",
    approval: "required",
    outbound: false,
    grant: false,
    attended_only: true,
  });
  expect(connector.tools.preview_card_transactions).not.toHaveProperty("attended_only");
  expect(connector.tools.submit_card_transactions.description).toContain("같은 입력을 다시 보내도 된다");
  expect(connector.tools.preview_card_transactions.description).toContain("같은 입력으로 다시 불러도 된다");
  // 저장되지 않은 것이 확실한 겹침은 결과를 모르는 것과 나눈다.
  expect(connector.errors.ACCOUNTBOOK_CARD_TRANSACTION_CONFLICT).toEqual({
    category: "unavailable",
    recovery: "retry_later",
  });
});

test("카드 내역 스킬은 새 거래를 묻지 않고, 애매한 거래와 취소만 결과 뒤에 묻고, 처리한 뒤에 끝낸다", () => {
  const dir = join(import.meta.dir, "../skills/accountbook-api");
  const skill = readFileSync(join(dir, "SKILL.md"), "utf8");
  const section = skill.split("## 카드 내역 가져오기")[1]!.split("\n## ")[0]!;
  // 스킬 도구가 없는 옛 설치는 본문만 받으므로 지켜야 할 원칙은 본문에도 있어야 한다.
  expect(section).toContain("references/card-transactions.md");
  expect(section).toContain("새 거래는 묻지 않고 `submit_card_transactions`로 넣는다");
  expect(section).toContain("사람이 없는 실행에서는 등록하지 않는다");
  expect(section).toContain("결과를 보인 뒤 한 번에 묻고, 답한 것만 `resolutions`로 보낸다");
  expect(section).toContain("삭제나 환급을 마친 뒤에만 `close`를 보낸다");
  expect(section).toContain("같은 입력을 그대로 다시 보낸다");

  const reference = readFileSync(join(dir, "references/card-transactions.md"), "utf8");
  const part = (title: string) => reference.split(`\n## ${title}\n`)[1]!.split("\n## ")[0]!;
  const split = part("나눠 보내기");
  expect(split).toMatch(/100건, 도구 인자는 16KB[\s\S]*40건을 넘으면 나눈다/);
  expect(split).toContain("이른 날짜부터 보낸다. 한 날짜의 줄은 한 요청에 모두 담는다");
  expect(split).toContain("구매일부터 취소일까지 모든 날짜를 한 요청에 담는다");
  expect(split).toContain("묶지 않고 날짜 순서대로 보낸다");
  expect(split).toContain("답을 받아 처리한 뒤 다음 요청을 보낸다");
  for (const reason of [
    "several_records", "several_transactions", "amount_differs", "merchant_differs", "card_differs",
    "installment_as_expense", "repeated_row", "recurring_scheduled", "resolution_failed",
  ])
    expect(part("애매한 거래")).toContain(`\`${reason}\``);
  const cancellation = part("취소");
  for (const status of [
    "already_handled", "purchase_pending", "not_recorded",
    "confirm_original", "confirm_delete", "confirm_refund",
  ])
    expect(cancellation).toContain(`| \`${status}\` |`);
  expect(cancellation).toMatch(/`delete_expense`[\s\S]*`update_expense`[\s\S]*성공한 뒤에[\s\S]*`action: "close"`를 보낸다/);
  expect(cancellation).toContain("`cancelTotal`을 그대로 더하지 않는다");
  expect(cancellation).toContain("`recordType`과 `recordUuid` 없이 `close`를 보낸다");
});

test("토스 미리보기의 차단 사유별 안내를 본문에서 따라갈 수 있다", () => {
  const dir = join(import.meta.dir, "../skills/accountbook-api");
  const preview = readFileSync(join(dir, "SKILL.md"), "utf8").split("### 미리보기")[1]!.split("### 등록")[0]!;
  expect(preview).toContain("references/screenshot-blockers.md");
  const blockers = readFileSync(join(dir, "references/screenshot-blockers.md"), "utf8");
  // 검증 코드가 내는 사유는 모두 표에 있어야 한다.
  const sources = ["screenshot-tools.ts", "screenshot-validation.ts"]
    .map((name) => readFileSync(join(import.meta.dir, "../src", name), "utf8"))
    .join("\n");
  const emitted = [...sources.matchAll(/:([a-z]+(?:_[a-z]+)+)`/g)].map((match) => match[1]!);
  expect(emitted.length).toBeGreaterThan(5);
  for (const reason of emitted) if (!/_confidence_/.test(reason)) expect(blockers).toContain(`\`${reason}\``);
});

test("삭제는 WRITE 승인 정책이며 상시 허락을 받지 않는다", () => {
  for (const name of ["delete_expense", "delete_income"]) {
    expect(connector.tools[name]).toMatchObject({
      risk: "WRITE",
      approval: "required",
      grant: false,
    });
    expect(connector.tools[name].identifiers).toEqual([
      "date",
      "amount",
      "description",
      "categoryName",
      ...(name === "delete_expense" ? ["recurringExpenseUuid"] : []),
    ]);
    expect(connector.tools[name].title).toContain("날짜·금액·내용·카테고리");
  }
});

test("삭제 도구는 MCP 목록과 deny 기본 정책의 허용 도구 목록에 모두 있다", () => {
  expect(connector.default_tool_policy).toBe("deny");
  for (const name of ["delete_expense", "delete_income"] as const) {
    expect(toolDefinitions[name]).toBeDefined();
    expect(connector.tools[name]).toBeDefined();
  }
});

test("삭제 스킬은 재조회·확인 뒤 한 건씩·반복지출 경고를 안내한다", () => {
  const skill = readFileSync(join(import.meta.dir, "../skills/accountbook-api/SKILL.md"), "utf8");
  const section = skill.split("## 수정과 삭제")[1].split("## 반복지출 수정")[0];
  expect(section).toContain("get_expense");
  expect(section).toContain("get_income");
  expect(section).toContain("한 건");
  expect(section).toContain("확인");
  expect(section).toContain("다시 기록되지 않으며, 설정은 남아 다음 납부 달부터 이어진다");
  expect(section).toContain("delete_expense");
  expect(section).toContain("delete_income");
  expect(skill).not.toContain("삭제는 지원하지 않는다");
});

test("환급 스킬은 수입으로 등록하지 않고 원래 지출을 찾아 합계로 고치게 안내한다", () => {
  const skill = readFileSync(join(import.meta.dir, "../skills/accountbook-api/SKILL.md"), "utf8");
  expect(skill.split("\n---\n")[0]).toContain("실비 보험금 받았어");
  const section = skill.split("## 환급")[1]!.split("\n## ")[0]!;
  expect(section).toContain("수입으로 등록하지 않고 원래 지출에 적는다");
  expect(section).toMatch(/list_expenses[\s\S]*get_expense[\s\S]*확인받는다[\s\S]*update_expense/);
  expect(section).toContain("이번에 받은 금액을 더한 합계");
  // 화면 가져오기는 일별 합계를 검증하려고 보험금 입금도 수입으로 등록한다.
  const registration = skill.split("### 등록\n")[1]!.split("\n## ")[0]!;
  expect(registration).toMatch(/list_expenses[\s\S]*지난달들까지 넓혀 `refundedOn`[\s\S]*이미 환급액으로 적은 돈[\s\S]*지울지 묻는다/);
  expect(section).toMatch(/list_incomes[\s\S]*두 번 반영되므로 보여 주고 지울지 묻는다/);
  for (const field of ["refundAmount", "refundedOn"]) {
    expect(section).toContain(field);
    for (const name of ["create_expense", "update_expense", "get_expense", "list_expenses"])
      expect(connector.tools[name].description).toContain(field);
  }
});

test("결제수단은 메모가 아니라 따로 적고, 비슷한 이름을 먼저 쓰고, 새로 만들면 알리게 안내한다", () => {
  const skill = readFileSync(join(import.meta.dir, "../skills/accountbook-api/SKILL.md"), "utf8");
  const section = skill.split("## 결제수단")[1]!.split("\n## ")[0]!;
  expect(section).toContain("메모에 적지 않고 `paymentMethodName`으로 보낸다");
  expect(section).toMatch(/list_payment_methods`에 비슷한 이름이 있으면 그 이름을 쓴다/);
  expect(section).toMatch(/paymentMethodCreated`가 있으면 만들었다고 알린다/);
  expect(section).toContain("clearPaymentMethod: true");
  expect(skill.split("### 미리보기")[1]!.split("### 등록")[0]!).toContain("newPaymentMethods");
  for (const name of ["create_expense", "update_expense", "get_expense", "list_expenses"])
    expect(connector.tools[name].description).toContain("paymentMethodName");
  for (const name of ["create_expense", "update_expense"])
    expect(connector.tools[name].description).toContain("비슷한 이름이 list_payment_methods에 있으면 그 이름을 쓴다");
  expect(connector.tools.preview_screenshot_import.description).toContain("newPaymentMethods");
});

test("고정비를 냈다는 말이면 확인 대기를 먼저 찾고, 이미 기록한 달은 새로 등록하지 않게 안내한다", () => {
  const skill = readFileSync(join(import.meta.dir, "../skills/accountbook-api/SKILL.md"), "utf8");
  expect(skill.split("\n---\n")[0]).toContain("자동차세 냈어");
  const section = skill.split("## 고정비 납부")[1]!.split("\n## ")[0]!;
  expect(section).toMatch(
    /먼저 `list_recurring_expenses`[\s\S]*RECORDED[\s\S]*pendingConfirmations[\s\S]*확인받아 `confirm_recurring_expense`[\s\S]*SCHEDULED[\s\S]*일반 지출로 등록/,
  );
  // 다음 달 예정 건을 가족이 먼저 확인했으면 이번 달 상태만으로는 알 수 없다.
  expect(section).toContain("지난달·이번 달·다음 달");
  // recurringExpenseUuid 는 설정마다 하나라 조회 기간과 날짜로 이번 납부의 기록인지 가려야 한다.
  expect(section).toMatch(/`RECORDED`면 `list_expenses`로 그 전달 1일부터 `dueDate`와 오늘 중 늦은 날까지 끝 페이지까지 읽는다/);
  expect(section).toMatch(/`recurringExpenseUuid`가 같은 기록을 날짜와 함께 보여 주고 이번 납부면 새로 등록하지 않는다/);
  // 낸 달은 이미 기록했고 다른 달만 대기로 남았을 때, 기록을 지운 달일 때도 묻는다.
  expect(section).toContain("다른 달 대기가 있으면 그것을 적을지 묻는다");
  expect(section).toContain("지운 달이라고 알리고 일반 지출로 적을지 묻는다");
  expect(connector.tools.create_expense.description).toContain("list_recurring_expenses의 확인 대기를 먼저 찾는다");
  const { risk, approval, outbound } = connector.tools.create_expense;
  expect(connector.tools.confirm_recurring_expense).toMatchObject({ risk, approval, outbound });
});

test("바로 실행되는 쓰기 앞에 중복 조회와 대화 확인을 두고 승인 카드를 말하지 않는다", () => {
  const dir = join(import.meta.dir, "../skills/accountbook-api");
  const skill = readFileSync(join(dir, "SKILL.md"), "utf8");
  const review = readFileSync(join(dir, "references/month-end-review.md"), "utf8");
  const descriptions = Object.values(connector.tools).map((tool) => (tool as { description: string }).description);
  for (const text of [skill, review, ...descriptions]) expect(text).not.toMatch(/승인 카드|승인해야|승인 요청/);
  expect(skill).toContain("같은 날짜의 내역을 조회해 금액이 같은 기록을 찾는다");
  expect(skill).toContain("삭제는 지울 내역을 보여 주고 대화에서 확인받은 뒤 한 건씩 부른다.");
  expect(review).toContain("사용자가 확인하기 전에는 `update_monthly_goals`를 부르지 않는다");
  expect(review).toContain("목표를 정할 달의 `get_monthly_goals`");
  expect(review).toContain("기존 금액과 바뀔 금액을 함께 보여 주고");
  expect(review).toContain("보여 준 적 없는 기존 금액을 바꾸게 되면");
});

test("서버 env 는 입력 칸과 운영자 설정, 사용자별 출력 디렉터리의 합과 같다", () => {
  const expected = [
    ...connector.fields.map((f: { env: string }) => f.env),
    ...connector.operator_env,
    connector.owner_output_env,
  ].sort();
  const server = mcp.mcpServers.accountbook.env;
  expect(Object.keys(server).sort()).toEqual(expected);
  for (const [name, value] of Object.entries(server))
    expect(String(value)).toMatch(new RegExp(`^\\$\\{${name}(:-)?\\}$`));
});

test("options.tool 과 verify.tool 은 readOnlyHint 가 true 인 도구다", () => {
  const registered = (
    createServer({
      ACCOUNTBOOK_API_BASE_URL: "https://example.invalid/api/v1",
      ACCOUNTBOOK_API_TOKEN: `fab_${"A".repeat(43)}`,
    }) as any
  )._registeredTools as Record<string, { annotations?: { readOnlyHint?: boolean } }>;
  const tools = [
    connector.verify.tool,
    ...connector.fields.flatMap((f: { options?: { tool: string } }) =>
      f.options ? [f.options.tool] : [],
    ),
  ];
  for (const tool of [...tools, "get_monthly_goals", "get_goal_progress", "get_budget_total_as_of", "get_briefing_lines"])
    expect(registered[tool]?.annotations?.readOnlyHint).toBe(true);
  expect(registered.update_monthly_goals?.annotations?.readOnlyHint).toBe(false);
});

test("errors 표의 값은 공통 어휘와 복구 계약만 쓴다", () => {
  const vocabulary = ["credential_rejected", "forbidden", "invalid_input", "unavailable"];
  const recovery = ["recheck", "reconnect", "fix_input", "retry_later"];
  for (const value of Object.values(connector.errors) as Array<
    string | { category: string; recovery?: string }
  >) {
    if (typeof value === "string") {
      expect([...vocabulary, "outcome_unknown"]).toContain(value);
      continue;
    }
    expect(vocabulary).toContain(value.category);
    if (value.recovery !== undefined) expect(recovery).toContain(value.recovery);
  }
});

test("도구 실행의 입력 오류는 unavailable 로 묻히지 않는다", () => {
  // 표에 없는 코드는 fos-assistant 가 unavailable 로 기록한다. 인자를 고치면 되는 오류는 표에 둔다.
  for (const code of [
    "ACCOUNTBOOK_INVALID_INPUT",
    "ACCOUNTBOOK_DELETE_CONFIRMATION_MISMATCH",
    "ACCOUNTBOOK_CATEGORY_SELECTION",
    "ACCOUNTBOOK_PAYMENT_METHOD_NOT_FOUND",
    "ACCOUNTBOOK_FAMILY_SELECTION",
    "ACCOUNTBOOK_NOT_FOUND",
    "ACCOUNTBOOK_IMPORT_CONFIRMATION_MISMATCH",
    "ACCOUNTBOOK_IMPORT_NOT_SUBMITTABLE",
  ])
    expect(connector.errors[code]).toMatchObject({ category: "invalid_input" });
  // 일부만 등록된 묶음은 미리보기를 다시 만들면 등록된 거래를 건너뛴다.
  expect(connector.errors.ACCOUNTBOOK_IMPORT_PARTIAL).toMatchObject({ recovery: "recheck" });
  expect(connector.errors.ACCOUNTBOOK_DELETE_CONFIRMATION_MISMATCH).toMatchObject({
    recovery: "recheck",
  });
  // 변경 요청을 보낸 뒤 결과를 읽지 못한 것만 결과를 모르는 것이다. 쓰기 전 조회 실패는 다시 시도한다.
  expect(connector.errors.ACCOUNTBOOK_OUTCOME_UNKNOWN).toBe("outcome_unknown");
  for (const code of ["ACCOUNTBOOK_NETWORK", "ACCOUNTBOOK_UNAVAILABLE"])
    expect(connector.errors[code]).toMatchObject({ recovery: "retry_later" });
});

test("모든 도구는 화면에 보일 한국어 제목을 가진다", () => {
  for (const [name, policy] of Object.entries(connector.tools) as Array<
    [string, { title?: string }]
  >) {
    expect(typeof policy.title, name).toBe("string");
    expect(policy.title!.length).toBeGreaterThan(0);
    expect(policy.title!.length).toBeLessThanOrEqual(80);
  }
});

test("사진을 받는 커넥터는 이미지를 보는 도구 묶음만 요청한다", () => {
  expect(connector.toolsets).toEqual(["vision"]);
  expect(connector.attachments).toBe(true);
});

test("스킬 본문은 설치하는 쪽의 지침 상한 안에 있고 링크가 없다", () => {
  const skills = join(import.meta.dir, "..", "skills");
  for (const entry of readdirSync(skills, { recursive: true }))
    expect(lstatSync(join(skills, String(entry))).isSymbolicLink()).toBe(false);
  let body = "";
  for (const name of readdirSync(skills)) {
    const text = readFileSync(join(skills, name, "SKILL.md"), "utf8");
    expect(text.startsWith("---\n")).toBe(true);
    const end = text.indexOf("\n---\n", 4);
    expect(end).toBeGreaterThan(0);
    body += text.slice(end + 5).trim() + "\n\n";
  }
  expect(body.length).toBeLessThanOrEqual(8000);
});
