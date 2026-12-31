"use client";

import { useState } from "react";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuLabel,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { ArrowLeft, LogOut, User, Users, Wallet } from "lucide-react";
import { Session } from "next-auth";
import { usePathname } from "next/navigation";
import { useAppRouter } from "@/lib/client/navigation";
import Link from "next/link";
import dynamic from "next/dynamic";
import { signOutAction } from "@/actions/auth/signout-action";
import { getFamiliesAction } from "@/actions/family/get-families-action";
import { FamilySelectorList } from "@/components/families/FamilySelectorList";
import { Skel } from "@/components/loading/Skel";
import type { Family } from "@/types/family";
import { toast } from "sonner";

interface HeaderProps {
  session: Session;
  selectedFamilyUuid: string | null;
}

const backButtonPaths = [
  "/categories",
  "/payment-methods",
  "/budget",
  "/notifications",
  "/settings",
  "/invite",
];

// TODO: SSR에서 훅 순서 불일치를 막기 위해 헤더 하위 클라이언트 위젯들을 클라이언트 전용으로 로딩.
// 추후 서버에서 필요한 데이터를 주입해 SSR/CSR 트리를 일치시키는 방향으로 개선 검토.
const FamilySelectorDropdown = dynamic(
  () =>
    import("@/components/families/FamilySelectorDropdown").then(
      (mod) => mod.FamilySelectorDropdown
    ),
  { ssr: false }
);

const NotificationBell = dynamic(
  () =>
    import("@/components/notifications/NotificationBell").then(
      (mod) => mod.NotificationBell
    ),
  { ssr: false }
);

export function Header({ session, selectedFamilyUuid }: HeaderProps) {
  const router = useAppRouter();
  const pathname = usePathname();
  const showBackButton = backButtonPaths.some(
    (path) => pathname === path || pathname.startsWith(`${path}/`)
  );

  const handleBack = () => {
    let enteredFromSameSite = false;
    if (document.referrer) {
      try {
        enteredFromSameSite = new URL(document.referrer).origin === window.location.origin;
      } catch {
        enteredFromSameSite = false;
      }
    }

    if (enteredFromSameSite) {
      router.back();
    } else {
      router.push("/menu");
    }
  };
  const [familySheetOpen, setFamilySheetOpen] = useState(false);
  const [sheetFamilies, setSheetFamilies] = useState<Family[]>([]);
  const [isLoadingFamilies, setIsLoadingFamilies] = useState(false);

  const handleOpenFamilySheet = async () => {
    setFamilySheetOpen(true);
    setIsLoadingFamilies(true);

    try {
      const result = await getFamiliesAction();
      if (result.success && result.data) {
        setSheetFamilies(result.data);
        return;
      }

      setFamilySheetOpen(false);
      toast.error("가족 목록을 불러오지 못했습니다.");
    } catch {
      setFamilySheetOpen(false);
      toast.error("가족 목록을 불러오지 못했습니다.");
    } finally {
      setIsLoadingFamilies(false);
    }
  };

  return (
    <>
      <header className="sticky top-0 z-50 border-b border-workspace-line bg-workspace-surface">
        <div className="mx-auto px-4 sm:px-6 lg:px-7">
          <div className="flex justify-between items-center h-14 md:h-16">
            <div className="flex min-w-0 items-center gap-2">
            {showBackButton && (
              <Button
                variant="ghost"
                aria-label="뒤로 가기"
                onClick={handleBack}
                className="size-11 p-0 lg:order-2"
              >
                <ArrowLeft className="size-6" />
              </Button>
            )}
            <Link
              href="/calendar"
              className={`flex items-center gap-2.5 font-semibold tracking-tight text-workspace-ink lg:order-1 hover:text-workspace-accent ${showBackButton ? "hidden lg:flex" : ""}`}
            >
              <span className="flex size-8 items-center justify-center rounded-lg bg-workspace-accent text-workspace-on-accent md:size-9">
                <Wallet className="size-4 md:size-5" strokeWidth={1.8} />
              </span>
              <span className="text-base md:text-lg">우리집 가계부</span>
            </Link>
            </div>

            <div className="flex items-center gap-2 md:gap-3">
              <div className="hidden md:block">
                <FamilySelectorDropdown selectedFamilyUuid={selectedFamilyUuid} />
              </div>
              {selectedFamilyUuid && (
                <NotificationBell familyUuid={selectedFamilyUuid} />
              )}
              <DropdownMenu>
                <DropdownMenuTrigger asChild>
                  <Button
                    variant="ghost"
                    className="w-8 h-8 md:w-9 md:h-9 p-0 rounded-full"
                  >
                    <Avatar className="w-8 h-8 md:w-9 md:h-9 ring-2 ring-brand-100">
                      <AvatarImage src={session.user?.image || ""} />
                      <AvatarFallback className="bg-workspace-accent-soft text-workspace-accent font-semibold text-xs md:text-sm">
                        {session.user?.name?.[0] || "U"}
                      </AvatarFallback>
                    </Avatar>
                  </Button>
                </DropdownMenuTrigger>
                <DropdownMenuContent align="end" className="w-56 bg-bg-elev border-border">
                  <DropdownMenuLabel>
                    <div className="flex flex-col space-y-1">
                      <p className="text-sm font-medium text-fg leading-none">
                        {session.user?.name}
                      </p>
                      <p className="text-xs text-fg-muted leading-none">
                        {session.user?.email}
                      </p>
                    </div>
                  </DropdownMenuLabel>
                  <DropdownMenuSeparator />

                  {/* 모바일 전용 — 가족 전환 진입점 */}
                  <DropdownMenuItem className="md:hidden" onClick={handleOpenFamilySheet}>
                    <Users className="mr-2 h-4 w-4" />
                    <span>가족 전환</span>
                  </DropdownMenuItem>
                  <DropdownMenuSeparator className="md:hidden" />

                  <DropdownMenuItem onClick={() => router.push("/settings")}>
                    <User className="mr-2 h-4 w-4" />
                    <span>설정</span>
                  </DropdownMenuItem>
                  <DropdownMenuSeparator />
                  <DropdownMenuItem
                    className="text-expense focus:text-expense"
                    // form 으로 감싸지 않는다. 메뉴가 닫히며 form 이 사라져 제출되지 않는다 (common-pitfalls CODE-7)
                    onSelect={(e) => {
                      e.preventDefault();
                      void signOutAction();
                    }}
                  >
                    <LogOut className="mr-2 h-4 w-4" />
                    <span>로그아웃</span>
                  </DropdownMenuItem>
                </DropdownMenuContent>
              </DropdownMenu>
            </div>
          </div>
        </div>
      </header>

      <Sheet open={familySheetOpen} onOpenChange={setFamilySheetOpen}>
        <SheetContent side="bottom" className="h-auto bg-bg-elev">
          <SheetHeader>
            <SheetTitle>가족 전환</SheetTitle>
          </SheetHeader>
          {isLoadingFamilies ? (
            <div aria-label="가족 목록을 불러오는 중" className="space-y-2 py-2">
              {[0, 1, 2].map((index) => <Skel key={index} h={36} r={6} />)}
            </div>
          ) : (
            <FamilySelectorList
              families={sheetFamilies}
              selectedFamilyUuid={selectedFamilyUuid ?? ""}
              onSelected={() => setFamilySheetOpen(false)}
            />
          )}
        </SheetContent>
      </Sheet>
    </>
  );
}
