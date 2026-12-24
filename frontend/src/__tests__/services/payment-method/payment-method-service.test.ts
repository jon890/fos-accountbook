import {
  serverApiDelete,
  serverApiGet,
  serverApiPost,
  serverApiPut,
} from "@/lib/server/api/client";
import {
  addedPaymentMethodResponseSchema,
  paymentMethodListResponseSchema,
} from "@/lib/schemas/responses/payment-method";
import {
  createPaymentMethod,
  deletePaymentMethod,
  getPaymentMethods,
  updatePaymentMethod,
} from "@/services/payment-method/payment-method-service";

jest.mock("@/lib/server/api/client", () => ({
  serverApiGet: jest.fn(),
  serverApiPost: jest.fn(),
  serverApiPut: jest.fn(),
  serverApiDelete: jest.fn(),
}));

const card = { uuid: "99999999-9999-4999-8999-000000000001", name: "생활비 카드" };

describe("결제수단 서비스", () => {
  it("가족의 결제수단 경로를 부르고 이름만 보낸다", async () => {
    await getPaymentMethods("family-1");
    await createPaymentMethod("family-1", "현금");
    await updatePaymentMethod("family-1", card.uuid, "현금");
    await deletePaymentMethod("family-1", card.uuid);

    const base = "/families/family-1/payment-methods";
    expect(serverApiGet).toHaveBeenCalledWith(base, expect.anything());
    expect(serverApiPost).toHaveBeenCalledWith(base, { name: "현금" }, expect.anything());
    expect(serverApiPut).toHaveBeenCalledWith(`${base}/${card.uuid}`, { name: "현금" }, expect.anything());
    expect(serverApiDelete).toHaveBeenCalledWith(`${base}/${card.uuid}`);
  });

  it("백엔드 응답 예시가 스키마를 통과하고, 추가 응답에 created 가 없으면 실패한다", () => {
    expect(paymentMethodListResponseSchema.safeParse([card]).success).toBe(true);
    expect(addedPaymentMethodResponseSchema.safeParse({ ...card, created: false }).success).toBe(true);
    expect(addedPaymentMethodResponseSchema.safeParse(card).success).toBe(false);
  });
});
