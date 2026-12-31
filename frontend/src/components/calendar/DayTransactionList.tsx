import { CalendarDays, Plus } from "lucide-react";
import { EmptyState } from "@/components/empty/EmptyState";
import { TransactionRow } from "@/components/transactions/TransactionRow";
import { Button } from "@/components/ui/button";
import { formatCurrency } from "@/lib/utils/format";
import { getMemberColor, type MemberColor } from "@/lib/utils/member-color";
import type { Expense } from "@/types/expense";
import type { Income } from "@/types/income";

export type CalendarTransaction = { type: "expense"; transaction: Expense } | { type: "income"; transaction: Income };

interface DayTransactionListProps {
  headingRef?: React.Ref<HTMLHeadingElement>;
  selectedDate: string;
  expenseTotal: number;
  expenses: Expense[];
  incomes: Income[];
  colors: Map<string, MemberColor>;
  onAdd: () => void;
  onEdit: (transaction: CalendarTransaction) => void;
}

export function DayTransactionList({ headingRef, selectedDate, expenseTotal, expenses, incomes, colors, onAdd, onEdit }: DayTransactionListProps) {
  const [year, month, day] = selectedDate.split("-").map(Number);
  const weekday = ["일", "월", "화", "수", "목", "금", "토"][new Date(Date.UTC(year, month - 1, day)).getUTCDay()];
  const dayExpenses = expenses.filter((transaction) => transaction.date.slice(0, 10) === selectedDate);
  const dayIncomes = incomes.filter((transaction) => transaction.date.slice(0, 10) === selectedDate);
  const incomeTotal = dayIncomes.reduce((total, transaction) => total + Math.abs(transaction.amount), 0);
  const transactions: CalendarTransaction[] = [
    ...dayExpenses.map((transaction): CalendarTransaction => ({ type: "expense", transaction })),
    ...dayIncomes.map((transaction): CalendarTransaction => ({ type: "income", transaction })),
  ];
  transactions.sort((left, right) => left.transaction.date.localeCompare(right.transaction.date));

  return (
    <section className="workspace-panel overflow-hidden">
      <div className="workspace-padding border-b border-workspace-line">
        <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
          <div>
            <p className="workspace-kicker mb-1">선택한 날짜</p>
            <h2 ref={headingRef} tabIndex={-1} className="workspace-section-title scroll-mt-[4.5rem] scroll-mb-[7rem] focus:outline-none md:scroll-mt-[5rem]">
              {month}월 {day}일 ({weekday})
            </h2>
          </div>
          <Button className="workspace-control text-workspace-accent" variant="outline" onClick={onAdd}><Plus className="size-4" />이 날짜에 추가</Button>
        </div>
        <div className="grid grid-cols-2 divide-x divide-workspace-line">
          <div className="pr-3">
            <p className="workspace-kicker">지출</p>
            <p className="workspace-amount mt-0.5 text-base text-workspace-danger min-[360px]:text-lg md:text-xl">{formatCurrency(expenseTotal)}</p>
          </div>
          {incomeTotal > 0 && <div className="pl-4">
            <p className="workspace-kicker">수입</p>
            <p className="workspace-amount mt-0.5 text-base text-workspace-positive min-[360px]:text-lg md:text-xl">+{formatCurrency(incomeTotal)}</p>
          </div>}
        </div>
      </div>
      {transactions.length === 0 ? (
        <EmptyState icon={CalendarDays} title="이 날 기록이 없어요" description="지출이나 수입을 기록해 보세요." />
      ) : (
        <ul className="divide-y divide-workspace-line px-4 md:px-6">
          {transactions.map((item) => {
            const member = getMemberColor(colors, item.transaction.userUuid);
            const excludeFromBudget =
              item.type === "expense" &&
              (item.transaction.excludeFromBudget ||
                item.transaction.category?.excludeFromBudget === true);
            return (
              <li key={`${item.type}-${item.transaction.uuid}`}>
                <TransactionRow
                  variant="compact"
                  kind={item.type}
                  tx={{
                    ...item.transaction,
                    excludeFromBudget,
                    createdBy: {
                      uuid: item.transaction.userUuid,
                      name: member.label,
                      colorClass: member.bgClass,
                    },
                  }}
                  onEdit={() => onEdit(item)}
                />
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}
