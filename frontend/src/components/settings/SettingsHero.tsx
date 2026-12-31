import type { Family } from "@/types/family";
import { Users, Wallet } from "lucide-react";

interface SettingsHeroProps {
  userName: string | null;
  userEmail: string | null;
  defaultFamily: Family | null;
}

export function SettingsHero({
  userName,
  userEmail,
  defaultFamily,
}: SettingsHeroProps) {
  return (
    <div className="space-y-5">
      <div>
        <p className="workspace-kicker mb-1">계정 · 환경 설정</p>
        <h1 className="workspace-page-title">설정</h1>
        <p className="mt-1 text-sm text-workspace-muted">가족, 예산, 화면과 연동 설정을 관리해요</p>
      </div>
      <section className="workspace-panel workspace-padding flex flex-wrap items-center justify-between gap-5">
        <div className="flex min-w-0 items-center gap-3">
          <div className="flex size-12 shrink-0 items-center justify-center rounded-full bg-workspace-accent-soft text-lg font-semibold text-workspace-accent">{(userName ?? "사용자")[0]}</div>
          <div className="min-w-0"><p className="workspace-section-title">{userName ?? "사용자"}</p><p className="break-all text-sm text-workspace-muted">{userEmail ?? ""}</p></div>
        </div>
        {defaultFamily ? (
          <div className="flex flex-wrap items-center gap-4 text-sm">
            <div className="flex items-center gap-2">
              <Users className="size-4 text-workspace-muted" />
              <div><p className="workspace-kicker">기본 가족</p><p className="font-medium text-workspace-ink">{defaultFamily.name}</p></div>
            </div>
            <div className="flex items-center gap-2">
              <Wallet className="size-4 text-workspace-muted" />
              <div><p className="workspace-kicker">월 예산</p><p className="workspace-amount text-workspace-ink">{defaultFamily.monthlyBudget > 0 ? `₩${defaultFamily.monthlyBudget.toLocaleString()}` : "미설정"}</p></div>
            </div>
          </div>
        ) : <p className="text-sm text-workspace-muted">기본 가족이 설정되지 않았습니다.</p>}
      </section>
    </div>
  );
}
