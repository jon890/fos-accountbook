import { cn } from "@/lib/client/utils";
import type { LucideIcon } from "lucide-react";
import type { ReactNode } from "react";

interface SettingsCardProps {
  icon: LucideIcon;
  title: string;
  subtitle?: string;
  children: ReactNode;
  className?: string;
}

export function SettingsCard({
  icon: Icon,
  title,
  subtitle,
  children,
  className,
}: SettingsCardProps) {
  return (
    <section
      aria-label={title}
      className={cn(
        "workspace-panel overflow-hidden",
        className
      )}
    >
      <div className="flex items-center gap-3 border-b border-workspace-line px-5 py-4">
        <div className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-workspace-subtle text-workspace-muted">
          <Icon size={17} strokeWidth={1.8} />
        </div>
        <div>
          <div className="workspace-section-title">
            {title}
          </div>
          {subtitle && (
            <div className="text-xs text-fg-muted mt-0.5">{subtitle}</div>
          )}
        </div>
      </div>
      <div className="py-2">{children}</div>
    </section>
  );
}
