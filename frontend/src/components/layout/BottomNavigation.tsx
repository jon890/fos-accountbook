"use client";

import { AddTransactionDialog } from "@/components/transactions/dialogs/AddTransactionDialog";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/client/utils";
import { BarChart3, CalendarDays, CreditCard, LayoutGrid, Plus, Wallet, Settings, Tags, Repeat2, Layers3 } from "lucide-react";
import Link from "next/link";
import { usePathname, useSearchParams } from "next/navigation";
import { Fragment, useState } from "react";

const tabs = [
  {
    href: "/calendar",
    label: "달력",
    icon: CalendarDays,
    paths: ["/calendar"],
  },
  {
    href: "/transactions",
    label: "내역",
    icon: CreditCard,
    paths: ["/transactions", "/expenses"],
  },
  {
    href: "/analytics",
    label: "분석",
    icon: BarChart3,
    paths: ["/analytics"],
  },
  {
    href: "/menu",
    label: "전체",
    icon: LayoutGrid,
    paths: ["/menu"],
  },
];

export function BottomNavigation() {
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const [dialogOpen, setDialogOpen] = useState(false);
  const hidden =
    pathname === "/families/create" ||
    pathname === "/families/select" ||
    pathname.startsWith("/invite/");

  if (hidden) {
    return null;
  }

  const isPath = (path: string) => pathname === path || pathname.startsWith(`${path}/`);
  const isTransactions = isPath("/transactions") || isPath("/expenses");
  const tab = searchParams.get("tab");
  const desktopSections = [
    { title: "가계부", links: [
      { href: "/calendar", label: "달력", icon: CalendarDays, active: isPath("/calendar") },
      { href: "/transactions", label: "내역", icon: CreditCard, active: isTransactions && !["recurring", "installments"].includes(tab ?? "") },
      { href: "/budget", label: "예산 관리", icon: Wallet, active: isPath("/budget") },
      { href: "/analytics", label: "분석", icon: BarChart3, active: isPath("/analytics") },
    ]},
    { title: "관리", links: [
      { href: "/transactions?tab=recurring", label: "정기 등록", icon: Repeat2, active: isTransactions && tab === "recurring" },
      { href: "/transactions?tab=installments", label: "할부", icon: Layers3, active: isTransactions && tab === "installments" },
      { href: "/categories", label: "카테고리", icon: Tags, active: isPath("/categories") },
      { href: "/settings", label: "설정", icon: Settings, active: isPath("/settings") },
      { href: "/menu", label: "전체 메뉴", icon: LayoutGrid, active: isPath("/menu") },
    ]},
  ];

  const defaultDate =
    pathname === "/calendar" ? searchParams.get("date") ?? undefined : undefined;

  return (
    <>
      <nav
        aria-label="주 메뉴"
        data-workspace-navigation
        className="fixed inset-x-0 bottom-0 z-50 border-t border-workspace-line bg-workspace-surface safe-area-pb lg:inset-x-auto lg:top-16 lg:bottom-0 lg:left-0 lg:w-[220px] lg:border-t-0 lg:border-r"
      >
        <div className="relative mx-auto flex h-16 items-center px-2 lg:hidden">
          {tabs.map(({ href, label, icon: Icon, paths }, index) => {
            const active = paths.some((path) => pathname.startsWith(path));
            return (
              <Fragment key={href}>
                {index === 2 && <div aria-hidden="true" className="h-full flex-1" />}
                <Link
                  href={href}
                  aria-current={active ? "page" : undefined}
                  className={cn("flex h-full flex-1 flex-col items-center justify-center gap-1 rounded-md text-workspace-muted focus-visible:outline-2 focus-visible:outline-workspace-accent", active && "text-workspace-accent")}
                >
                  <span className={cn("flex h-7 w-12 items-center justify-center rounded-lg", active && "bg-workspace-accent-soft")}><Icon className="size-5" strokeWidth={active ? 2 : 1.7} /></span>
                  <span className={cn("text-xs", active && "font-semibold")}>{label}</span>
                </Link>
              </Fragment>
            );
          })}
          <Button
            type="button"
            aria-label="거래 추가"
            onClick={() => setDialogOpen(true)}
            className="absolute bottom-5 left-1/2 size-[52px] -translate-x-1/2 rounded-full border-4 border-workspace-surface bg-workspace-accent p-0 text-workspace-on-accent hover:bg-workspace-accent/90"
          >
            <Plus className="size-6" strokeWidth={2.2} />
          </Button>
        </div>
        <div className="hidden h-full flex-col gap-6 overflow-y-auto px-4 py-5 lg:flex">
          <Button type="button" onClick={() => setDialogOpen(true)} className="workspace-button w-full justify-start px-4" aria-label="거래 추가">
            <Plus className="size-5" /> 거래 추가
          </Button>
          {desktopSections.map((section) => (
            <div key={section.title} className="space-y-1">
              <p className="workspace-kicker px-3 pb-1">{section.title}</p>
              {section.links.map(({ href, label, icon: Icon, active }) => (
                <Link key={href} href={href} aria-current={active ? "page" : undefined}
                  className={cn("flex min-h-10 items-center gap-3 rounded-workspace-control px-3 text-sm font-medium text-workspace-muted hover:bg-workspace-subtle focus-visible:outline-2 focus-visible:outline-workspace-accent", active && "bg-workspace-accent-soft font-semibold text-workspace-accent")}>
                  <Icon className="size-[18px] shrink-0" strokeWidth={1.8} /> {label}
                </Link>
              ))}
            </div>
          ))}
        </div>
      </nav>
      <AddTransactionDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        defaultType="expense"
        defaultDate={defaultDate}
      />
    </>
  );
}
