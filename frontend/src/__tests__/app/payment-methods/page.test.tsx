import { getSelectedFamilyAction } from "@/actions/family/get-selected-family-action";
import { createPaymentMethodAction } from "@/actions/payment-method/create-payment-method-action";
import { deletePaymentMethodAction } from "@/actions/payment-method/delete-payment-method-action";
import { getPaymentMethodsAction } from "@/actions/payment-method/get-payment-methods-action";
import { updatePaymentMethodAction } from "@/actions/payment-method/update-payment-method-action";
import PaymentMethodsPage from "@/app/(authenticated)/payment-methods/page";
import { publishScreenFamily } from "@/components/families/screen-family";
import { handleActionError } from "@/lib/server/action-result-handler";
import { act, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { redirect } from "next/navigation";
import { toast } from "sonner";

const mockRefresh = jest.fn();

jest.mock("@/actions/family/get-selected-family-action", () => ({ getSelectedFamilyAction: jest.fn() }));
jest.mock("@/actions/payment-method/create-payment-method-action", () => ({ createPaymentMethodAction: jest.fn() }));
jest.mock("@/actions/payment-method/delete-payment-method-action", () => ({ deletePaymentMethodAction: jest.fn() }));
jest.mock("@/actions/payment-method/get-payment-methods-action", () => ({ getPaymentMethodsAction: jest.fn() }));
jest.mock("@/actions/payment-method/update-payment-method-action", () => ({ updatePaymentMethodAction: jest.fn() }));
jest.mock("@/lib/server/action-result-handler", () => ({ handleActionError: jest.fn() }));
jest.mock("@/hooks/useMediaQuery", () => ({ useMediaQuery: () => true }));
jest.mock("@/lib/client/navigation", () => ({ useAppRouter: () => ({ refresh: mockRefresh }) }));
jest.mock("sonner", () => ({ toast: { error: jest.fn(), success: jest.fn() } }));
jest.mock("next/navigation", () => ({
  redirect: jest.fn((url: string) => {
    throw new Error(`redirect:${url}`);
  }),
}));

const FAMILY = "family-1";
const card = { uuid: "p-card", name: "생활비 카드" };
const cash = { uuid: "p-cash", name: "현금" };

async function openPage(paymentMethods = [card, cash]) {
  jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: paymentMethods });
  act(() => publishScreenFamily(FAMILY));
  render(await PaymentMethodsPage());
  return userEvent.setup();
}

describe("결제수단 화면", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.mocked(getSelectedFamilyAction).mockResolvedValue({ success: true, data: FAMILY });
  });

  afterEach(() => act(() => publishScreenFamily(null)));

  it("목록을 받은 순서대로 보인다", async () => {
    await openPage();

    const items = within(screen.getByRole("list", { name: "결제수단 목록" })).getAllByRole("listitem");
    expect(items.map((item) => item.textContent)).toEqual(["생활비 카드", "현금"]);
  });

  it("등록한 것이 없으면 빈 화면을 안내한다", async () => {
    await openPage([]);
    expect(screen.getByText("등록된 결제수단이 없습니다")).toBeInTheDocument();
  });

  it("가족이 없으면 가족 만들기로 보낸다", async () => {
    jest.mocked(getSelectedFamilyAction).mockResolvedValue({ success: true, data: null } as never);
    await expect(PaymentMethodsPage()).rejects.toThrow("redirect:/families/create");
    expect(redirect).toHaveBeenCalledWith("/families/create");
  });

  it("조회에 실패하면 빈 목록이 아니라 실패를 알린다", async () => {
    jest.mocked(getPaymentMethodsAction).mockResolvedValue({
      success: false,
      error: { code: "C003", message: "실패" },
    });
    render(await PaymentMethodsPage());

    expect(screen.getByText("결제수단을 불러올 수 없습니다")).toBeInTheDocument();
    expect(screen.queryByText("등록된 결제수단이 없습니다")).not.toBeInTheDocument();
  });

  it("세션이 만료돼 조회에 실패하면 로그인 처리로 넘긴다", async () => {
    const failure = { success: false, error: { code: "A002", message: "세션이 만료되었습니다" } } as const;
    jest.mocked(getPaymentMethodsAction).mockResolvedValue(failure);
    await PaymentMethodsPage();
    expect(handleActionError).toHaveBeenCalledWith(failure);
  });

  it("추가하면 화면의 가족에 저장하고 창을 닫는다", async () => {
    jest.mocked(createPaymentMethodAction).mockResolvedValue({
      success: true,
      data: { uuid: "p-new", name: "체크카드", created: true },
    });
    const user = await openPage();
    await user.click(screen.getByRole("button", { name: "결제수단 추가" }));
    expect(screen.getByRole("button", { name: "저장" })).toBeDisabled();
    await user.type(screen.getByLabelText("이름"), "체크카드{Enter}");

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(createPaymentMethodAction).toHaveBeenCalledWith("체크카드", FAMILY);
    expect(toast.success).toHaveBeenCalledWith("결제수단을 추가했어요");
  });

  it("이미 목록에 있는 이름을 추가하면 이미 있다고 알린다", async () => {
    jest.mocked(createPaymentMethodAction).mockResolvedValue({ success: true, data: { ...cash, created: false } });
    const user = await openPage();
    await user.click(screen.getByRole("button", { name: "결제수단 추가" }));
    await user.type(screen.getByLabelText("이름"), "현금{Enter}");

    await waitFor(() => expect(toast.success).toHaveBeenCalledWith("이미 있는 결제수단이에요: 현금"));
  });

  it("이름을 바꾸면 지금 이름에서 시작해 화면의 가족에 저장한다", async () => {
    jest.mocked(updatePaymentMethodAction).mockResolvedValue({ success: true, data: { ...card, name: "공용 카드" } });
    const user = await openPage();
    await user.click(screen.getByRole("button", { name: "생활비 카드 이름 변경" }));
    const input = screen.getByLabelText("이름");
    expect(input).toHaveValue("생활비 카드");
    await user.clear(input);
    await user.type(input, "공용 카드");
    await user.click(screen.getByRole("button", { name: "저장" }));

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(updatePaymentMethodAction).toHaveBeenCalledWith(card.uuid, "공용 카드", FAMILY);
  });

  it("같은 이름이 있으면 이유를 알리고 적은 이름을 남긴다", async () => {
    jest.mocked(updatePaymentMethodAction).mockResolvedValue({
      success: false,
      error: { code: "PM002", message: "같은 이름의 결제수단이 있습니다" },
    });
    const user = await openPage();
    await user.click(screen.getByRole("button", { name: "생활비 카드 이름 변경" }));
    await user.clear(screen.getByLabelText("이름"));
    await user.type(screen.getByLabelText("이름"), "현금{Enter}");

    await waitFor(() => expect(toast.error).toHaveBeenCalledWith("같은 이름의 결제수단이 있습니다"));
    expect(screen.getByLabelText("이름")).toHaveValue("현금");
  });

  it("이름을 바꾸는 사이 삭제됐으면 창을 닫고 목록을 새로 받는다", async () => {
    jest.mocked(updatePaymentMethodAction).mockResolvedValue({
      success: false,
      error: { code: "PM001", message: "결제수단을 찾을 수 없습니다" },
    });
    const user = await openPage();
    await user.click(screen.getByRole("button", { name: "생활비 카드 이름 변경" }));
    await user.click(screen.getByRole("button", { name: "저장" }));

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(mockRefresh).toHaveBeenCalledTimes(1);
  });

  it("창을 연 뒤 가족이 바뀌어 거절되면 알리고 창을 닫는다", async () => {
    jest.mocked(createPaymentMethodAction).mockResolvedValue({
      success: false,
      error: { code: "F003", message: "가족이 바뀌었습니다" },
    });
    const user = await openPage();
    await user.click(screen.getByRole("button", { name: "결제수단 추가" }));
    act(() => publishScreenFamily("family-2"));
    await user.type(screen.getByLabelText("이름"), "체크카드{Enter}");

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(createPaymentMethodAction).toHaveBeenCalledWith("체크카드", FAMILY);
    expect(toast.error).toHaveBeenCalledWith("가족이 바뀌었습니다");
  });

  it("삭제는 확인창을 거치고, 취소하면 삭제하지 않는다", async () => {
    jest.mocked(deletePaymentMethodAction).mockResolvedValue({ success: true, data: undefined });
    const user = await openPage();
    await user.click(screen.getByRole("button", { name: "생활비 카드 삭제" }));
    expect(screen.getByRole("alertdialog")).toHaveTextContent("지난 지출에는 이름이 그대로 남아요");
    await user.click(screen.getByRole("button", { name: "취소" }));
    expect(deletePaymentMethodAction).not.toHaveBeenCalled();

    await user.click(screen.getByRole("button", { name: "생활비 카드 삭제" }));
    await user.click(screen.getByRole("button", { name: "삭제" }));
    await waitFor(() => expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument());
    expect(deletePaymentMethodAction).toHaveBeenCalledWith(card.uuid);
    expect(toast.success).toHaveBeenCalledWith("결제수단을 삭제했어요");
  });

  it.each([
    ["이름을 바꾸는", "생활비 카드 이름 변경", "저장", updatePaymentMethodAction],
    ["삭제하는", "생활비 카드 삭제", "삭제", deletePaymentMethodAction],
  ])("%s 중에는 Esc 로 닫히지 않아, 늦은 응답이 그 사이 연 다른 창을 닫지 않는다", async (_, open, submit, action) => {
    let finish!: () => void;
    jest.mocked(action).mockReturnValue(
      new Promise<never>((resolve) => {
        finish = () => resolve({ success: true, data: card } as never);
      }),
    );
    const user = await openPage();
    await user.click(screen.getByRole("button", { name: open }));
    await user.click(screen.getByRole("button", { name: submit }));
    await user.keyboard("{Escape}");

    expect(document.querySelector('[role$="dialog"]')).toBeInTheDocument();
    await act(async () => finish());
    await waitFor(() => expect(document.querySelector('[role$="dialog"]')).not.toBeInTheDocument());
  });
});
