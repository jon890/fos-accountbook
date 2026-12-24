/** 가족이 함께 쓰는 결제수단 */
export interface PaymentMethod {
  uuid: string;
  name: string;
}

/** 추가한 결과. 같은 이름이 이미 있거나 삭제한 것을 되살렸으면 created 가 false 다 */
export interface AddedPaymentMethod extends PaymentMethod {
  created: boolean;
}
