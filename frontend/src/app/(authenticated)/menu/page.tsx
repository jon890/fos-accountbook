import { getFamiliesAction } from "@/actions/family/get-families-action";
import { getFamilyMembersAction } from "@/actions/family/get-family-members-action";
import { auth } from "@/lib/server/auth";
import {
  getActionDataOrDefault,
  handleActionError,
} from "@/lib/server/action-result-handler";
import { redirect } from "next/navigation";
import { MenuPageClient } from "./_components/MenuPageClient";

export default async function MenuPage() {
  const session = await auth();
  if (!session?.user) {
    redirect("/auth/signin");
  }

  const selectedFamilyUuid = session.user.profile?.defaultFamilyUuid;
  if (!selectedFamilyUuid) {
    redirect("/families/create");
  }

  const [result, membersResult] = await Promise.all([
    getFamiliesAction(),
    getFamilyMembersAction(),
  ]);
  if (!result.success) {
    const isAuthError = result.error.code === "A001" || result.error.code === "A002";
    if (isAuthError) {
      handleActionError(result);
    }
    throw new Error(result.error.message);
  }

  const selectedFamily = result.data.find(
    (family) => family.uuid === selectedFamilyUuid
  );
  if (!selectedFamily) {
    redirect("/families/select");
  }

  // 역할을 조회하지 못하면 초대 버튼을 숨긴다. 실제 권한은 백엔드가 확인한다.
  const canInvite = getActionDataOrDefault(membersResult, []).some(
    (member) =>
      member.userUuid === session.user.userUuid && member.role === "OWNER"
  );

  return (
    <MenuPageClient
      familyName={selectedFamily.name}
      userName={session.user.name ?? "사용자"}
      selectedFamilyUuid={selectedFamilyUuid}
      canInvite={canInvite}
    />
  );
}
