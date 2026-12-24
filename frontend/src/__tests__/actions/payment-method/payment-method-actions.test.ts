import { createPaymentMethodAction } from "@/actions/payment-method/create-payment-method-action";
import { deletePaymentMethodAction } from "@/actions/payment-method/delete-payment-method-action";
import { getPaymentMethodsAction } from "@/actions/payment-method/get-payment-methods-action";
import { updatePaymentMethodAction } from "@/actions/payment-method/update-payment-method-action";
import { ActionError, type ActionResult } from "@/lib/errors";
import { ServerApiError } from "@/lib/server/api/types";
import { getSelectedFamilyUuid, requireAuth } from "@/lib/server/auth/auth-helpers";
import * as service from "@/services/payment-method/payment-method-service";
import { revalidatePath } from "next/cache";

jest.mock("@/lib/server/auth/auth-helpers", () => ({
  requireAuth: jest.fn(),
  getSelectedFamilyUuid: jest.fn(),
}));
jest.mock("@/services/payment-method/payment-method-service", () => ({
  getPaymentMethods: jest.fn(),
  createPaymentMethod: jest.fn(),
  updatePaymentMethod: jest.fn(),
  deletePaymentMethod: jest.fn(),
}));
jest.mock("next/cache", () => ({ revalidatePath: jest.fn() }));

const FAMILY = "11111111-1111-4111-8111-111111111111";
const UUID = "99999999-9999-4999-8999-000000000001";
const card = { uuid: UUID, name: "생활비 카드" };

const actions: [string, () => Promise<ActionResult<unknown>>, unknown][] = [
  ["조회", () => getPaymentMethodsAction(), service.getPaymentMethods],
  ["추가", () => createPaymentMethodAction("생활비 카드", FAMILY), service.createPaymentMethod],
  ["이름 변경", () => updatePaymentMethodAction(UUID, "생활비 카드", FAMILY), service.updatePaymentMethod],
  ["삭제", () => deletePaymentMethodAction(UUID), service.deletePaymentMethod],
];

describe("결제수단 액션", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.spyOn(console, "error").mockImplementation(() => {});
    jest.mocked(requireAuth).mockResolvedValue({ id: "user" } as never);
    jest.mocked(getSelectedFamilyUuid).mockResolvedValue(FAMILY);
    jest.mocked(service.getPaymentMethods).mockResolvedValue([card]);
    jest.mocked(service.createPaymentMethod).mockResolvedValue({ ...card, created: true });
    jest.mocked(service.updatePaymentMethod).mockResolvedValue(card);
    jest.mocked(service.deletePaymentMethod).mockResolvedValue(undefined);
  });

  afterEach(() => jest.restoreAllMocks());

  it("선택한 가족의 목록을 돌려준다", async () => {
    expect(await getPaymentMethodsAction()).toEqual({ success: true, data: [card] });
    expect(service.getPaymentMethods).toHaveBeenCalledWith(FAMILY);
  });

  it("추가하면 이름의 공백을 정리해 저장하고, 결제수단과 거래 화면을 다시 그린다", async () => {
    const result = await createPaymentMethodAction("  생활비 \u3000 카드 ", FAMILY);

    expect(result).toEqual({ success: true, data: { ...card, created: true } });
    expect(service.createPaymentMethod).toHaveBeenCalledWith(FAMILY, "생활비 카드");
    expect(jest.mocked(revalidatePath).mock.calls.map(([path]) => path)).toEqual(
      expect.arrayContaining(["/payment-methods", "/transactions", "/calendar"]),
    );
  });

  it("이름 변경과 삭제는 고른 결제수단에만 적용한다", async () => {
    await updatePaymentMethodAction(UUID, "공용 카드", FAMILY);
    await deletePaymentMethodAction(UUID);

    expect(service.updatePaymentMethod).toHaveBeenCalledWith(FAMILY, UUID, "공용 카드");
    expect(service.deletePaymentMethod).toHaveBeenCalledWith(FAMILY, UUID);
  });

  it.each([
    ["빈 이름", "   ", "결제수단 이름을 입력해 주세요"],
    ["51자 이름", "가".repeat(51), "결제수단 이름은 50자까지 쓸 수 있어요"],
  ])("%s은 저장하지 않고 이유를 알린다", async (_, name, message) => {
    for (const result of [
      await createPaymentMethodAction(name, FAMILY),
      await updatePaymentMethodAction(UUID, name, FAMILY),
    ]) {
      expect(result).toMatchObject({ success: false, error: { code: "C001", message } });
    }
    expect(service.createPaymentMethod).not.toHaveBeenCalled();
    expect(service.updatePaymentMethod).not.toHaveBeenCalled();
  });

  it("50자 이름은 저장한다", async () => {
    expect((await createPaymentMethodAction("가".repeat(50), FAMILY)).success).toBe(true);
  });

  it("UUID 형식이 아니면 이름을 바꾸거나 삭제하지 않는다", async () => {
    expect(await updatePaymentMethodAction("../x", "카드", FAMILY)).toMatchObject({ error: { code: "C001" } });
    expect(await deletePaymentMethodAction("../x")).toMatchObject({ error: { code: "C001" } });
    expect(service.updatePaymentMethod).not.toHaveBeenCalled();
    expect(service.deletePaymentMethod).not.toHaveBeenCalled();
  });

  it.each(actions)("로그인하지 않았으면 %s하지 않는다", async (_, act, serviceFn) => {
    jest.mocked(requireAuth).mockRejectedValue(ActionError.unauthorized());

    expect(await act()).toMatchObject({ success: false, error: { code: "A001" } });
    expect(serviceFn).not.toHaveBeenCalled();
  });

  it.each(actions)("가족을 고르지 않았으면 %s하지 않는다", async (_, act, serviceFn) => {
    jest.mocked(getSelectedFamilyUuid).mockResolvedValue(null);

    expect(await act()).toMatchObject({ success: false, error: { code: "F002" } });
    expect(serviceFn).not.toHaveBeenCalled();
  });

  it("같은 이름으로 바꾸면 백엔드가 준 이유를 그대로 알린다", async () => {
    const body = { code: "PM002", message: "같은 이름의 결제수단이 있습니다" };
    jest.mocked(service.updatePaymentMethod).mockRejectedValue(new ServerApiError(body.message, 409, body));

    expect(await updatePaymentMethodAction(UUID, "현금", FAMILY)).toMatchObject({ success: false, error: body });
  });

  it("이미 삭제된 결제수단이면 백엔드가 준 이유를 그대로 알린다", async () => {
    const body = { code: "PM001", message: "결제수단을 찾을 수 없습니다" };
    jest.mocked(service.deletePaymentMethod).mockRejectedValue(new ServerApiError(body.message, 404, body));

    expect(await deletePaymentMethodAction(UUID)).toMatchObject({ success: false, error: body });
  });

  it("그 밖의 실패는 기본 문구로 알린다", async () => {
    jest.mocked(service.createPaymentMethod).mockRejectedValue(new ServerApiError("boom", 500));

    const result = await createPaymentMethodAction("카드", FAMILY);

    expect(result.success).toBe(false);
    expect(result).not.toMatchObject({ error: { message: "boom" } });
  });
});
