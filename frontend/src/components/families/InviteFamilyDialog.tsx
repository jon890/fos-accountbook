/**
 * 가족 초대 다이얼로그
 */

"use client";

import { createInvitationLinkAction } from "@/actions/invitation/create-invitation-link-action";
import { deleteInvitationAction } from "@/actions/invitation/delete-invitation-action";
import { getActiveInvitationsAction } from "@/actions/invitation/get-active-invitations-action";
import {
  useFamilyAtOpen,
  useScreenFamily,
} from "@/components/families/screen-family";
import { closeIfFamilyMismatch } from "@/components/transactions/dialogs/family-mismatch";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { ErrorCode } from "@/lib/errors/error-code";
import type { InvitationInfo } from "@/types/invitation";
import { format } from "date-fns";
import { ko } from "date-fns/locale";
import {
  Check,
  Copy,
  Link as LinkIcon,
  Loader2,
  Trash2,
  UserPlus,
} from "lucide-react";
import { useEffect, useEffectEvent, useRef, useState } from "react";
import { toast } from "sonner";

interface InviteFamilyDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

export function InviteFamilyDialog({
  open,
  onOpenChange,
}: InviteFamilyDialogProps) {
  const [isCreating, setIsCreating] = useState(false);
  const screenFamily = useScreenFamily();
  const familyAtOpen = useFamilyAtOpen(open);
  // 복사는 서버를 거치지 않는다. 창을 닫았다 열거나 창 뒤의 화면이 바뀌어도 화면의 가족 링크만 보이게 어느 가족의 목록인지 함께 둔다
  const [loaded, setLoaded] = useState<{
    familyUuid: string;
    invitations: InvitationInfo[];
  } | null>(null);
  const invitations =
    loaded?.familyUuid === screenFamily ? loaded.invitations : [];
  const [copiedToken, setCopiedToken] = useState<string | null>(null);
  const requestVersion = useRef(0);
  const copyTimeout = useRef<ReturnType<typeof setTimeout> | null>(null);
  const mounted = useRef(false);

  /** @param afterChange 만들거나 지운 뒤면 true. 이미 끝난 일을 저장하지 않았다고 알리지 않고 창만 닫는다 */
  const loadInvitations = async (afterChange = false) => {
    const version = requestVersion.current;
    try {
      const result = await getActiveInvitationsAction(familyAtOpen);
      if (version !== requestVersion.current) {
        return;
      }
      if (result.success) {
        setLoaded({ familyUuid: familyAtOpen, invitations: result.data });
      } else if (afterChange && result.error.code === ErrorCode.NOT_FAMILY_MEMBER) {
        // 닫힌 뒤에 이어질 복사도 멈춘다
        requestVersion.current += 1;
        onOpenChange(false);
      } else if (!closeIfFamilyMismatch(result.error, () => onOpenChange(false))) {
        toast.error(result.error.message);
      }
    } catch {
      if (version === requestVersion.current) {
        toast.error("초대 목록을 불러오지 못했습니다");
      }
    }
  };
  const loadOnOpen = useEffectEvent(loadInvitations);

  useEffect(() => {
    if (!open) {
      return;
    }

    requestVersion.current += 1;
    const load = async () => {
      await loadOnOpen();
    };
    void load();
    return () => {
      requestVersion.current += 1;
    };
  }, [open]);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      if (copyTimeout.current) {
        clearTimeout(copyTimeout.current);
      }
    };
  }, []);

  const handleCreateInvitation = async () => {
    const version = requestVersion.current;
    setIsCreating(true);
    try {
      const result = await createInvitationLinkAction(familyAtOpen);
      if (version !== requestVersion.current) {
        return;
      }

      if (result.success) {
        toast.success("초대 링크가 생성되었습니다");
        await loadInvitations(true);
        if (version !== requestVersion.current) {
          return;
        }

        // 자동으로 클립보드에 복사
        await copyToClipboard(result.data.inviteUrl, result.data.token);
      } else if (!closeIfFamilyMismatch(result.error, () => onOpenChange(false))) {
        toast.error(result.error.message);
      }
    } catch {
      if (version === requestVersion.current) {
        toast.error("초대 링크 생성에 실패했습니다");
      }
    } finally {
      if (mounted.current) {
        setIsCreating(false);
      }
    }
  };

  const copyToClipboard = async (url: string, token: string) => {
    const version = requestVersion.current;
    try {
      await navigator.clipboard.writeText(url);
      if (version !== requestVersion.current) {
        return;
      }
      setCopiedToken(token);
      toast.success("초대 링크가 복사되었습니다!");

      // 2초 후 복사 상태 초기화
      if (copyTimeout.current) {
        clearTimeout(copyTimeout.current);
      }
      copyTimeout.current = setTimeout(() => {
        setCopiedToken(null);
      }, 2000);
    } catch {
      if (version === requestVersion.current) {
        toast.error("복사에 실패했습니다");
      }
    }
  };

  const handleDeleteInvitation = async (uuid: string) => {
    const version = requestVersion.current;
    try {
      const result = await deleteInvitationAction(uuid);
      if (version !== requestVersion.current) {
        return;
      }

      if (result.success) {
        toast.success("초대가 삭제되었습니다");
        await loadInvitations(true);
      } else {
        toast.error(result.error.message);
      }
    } catch {
      if (version === requestVersion.current) {
        toast.error("초대 삭제에 실패했습니다");
      }
    }
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle className="flex items-center space-x-2">
            <UserPlus className="w-5 h-5" />
            <span>가족 초대</span>
          </DialogTitle>
          <DialogDescription>
            초대 링크를 생성하여 가족 구성원을 추가하세요 (72시간 유효)
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4 overflow-x-hidden">
          {/* 초대 링크 생성 버튼 */}
          <Button
            onClick={handleCreateInvitation}
            disabled={isCreating}
            className="w-full gradient-primary hover:opacity-90"
          >
            {isCreating ? (
              <>
                <Loader2 className="w-4 h-4 mr-2 animate-spin" />
                생성 중...
              </>
            ) : (
              <>
                <LinkIcon className="w-4 h-4 mr-2" />새 초대 링크 생성
              </>
            )}
          </Button>

          {/* 활성 초대 목록 */}
          {invitations.length > 0 && (
            <div className="space-y-2">
              <h4 className="text-sm font-semibold text-fg">
                활성 초대 링크
              </h4>

              {invitations.map((invitation) => (
                <div
                  key={invitation.uuid}
                  className="bg-bg-muted rounded-lg p-3 space-y-2"
                >
                  <div className="flex items-center gap-2">
                    <div className="flex-1 min-w-0">
                      <p className="text-xs text-fg-muted mb-1">
                        만료:{" "}
                        {format(
                          new Date(invitation.expiresAt),
                          "M월 d일 HH:mm",
                          { locale: ko }
                        )}
                      </p>
                      <div className="w-full overflow-hidden">
                        <p className="text-xs font-mono text-fg truncate">
                          {invitation.inviteUrl}
                        </p>
                      </div>
                    </div>

                    <div className="flex items-center gap-1 flex-shrink-0">
                      <Button
                        aria-label="초대 링크 복사"
                        size="sm"
                        variant="ghost"
                        onClick={() =>
                          copyToClipboard(
                            invitation.inviteUrl,
                            invitation.token
                          )
                        }
                        className="h-8 w-8 p-0"
                      >
                        {copiedToken === invitation.token ? (
                          <Check className="w-4 h-4 text-income" />
                        ) : (
                          <Copy className="w-4 h-4" />
                        )}
                      </Button>

                      <Button
                        aria-label="초대 링크 삭제"
                        size="sm"
                        variant="ghost"
                        onClick={() => handleDeleteInvitation(invitation.uuid)}
                        className="h-8 w-8 p-0 text-expense hover:text-expense hover:bg-expense/10"
                      >
                        <Trash2 className="w-4 h-4" />
                      </Button>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}

          {/* 안내 메시지 */}
          <div className="bg-brand-50 rounded-lg p-3">
            <p className="text-sm text-brand-700">
              💡 초대 링크를 여자친구에게 공유하면 함께 가계부를 관리할 수
              있습니다!
            </p>
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
