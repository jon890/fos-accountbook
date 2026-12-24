export type UserProfile = {
  timezone: string; // 예: Asia/Seoul
  language: string; // 두 글자 소문자. 예: ko
  currency: string; // 세 글자 대문자. 예: KRW
  defaultFamilyUuid: string | null; // 가족을 고르기 전에는 null
};
