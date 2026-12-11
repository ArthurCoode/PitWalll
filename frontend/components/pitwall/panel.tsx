import type { ReactNode } from "react";

/** Moldura padrão das seções do painel: título em caixa alta, metadado e ações à direita. */
export function Panel({
  title,
  meta,
  actions,
  children,
  className = "",
}: {
  title: string;
  meta?: ReactNode;
  actions?: ReactNode;
  children: ReactNode;
  className?: string;
}) {
  return (
    <section className={`rise min-w-0 rounded-lg border border-line bg-surface ${className}`} aria-label={title}>
      <header className="flex min-h-10 flex-wrap items-center gap-x-3 gap-y-1 border-b border-line px-4 py-2">
        <h2 className="text-[11px] font-semibold uppercase tracking-[0.16em] text-muted">{title}</h2>
        {meta && <span className="text-[11px] text-muted/80">{meta}</span>}
        {actions && <div className="ml-auto flex items-center gap-2">{actions}</div>}
      </header>
      {children}
    </section>
  );
}

/** Seletor nativo com o estilo do painel (acessível por teclado e leitor de tela). */
export function Select({
  label,
  value,
  onChange,
  children,
}: {
  label: string;
  value: string | number;
  onChange: (value: string) => void;
  children: ReactNode;
}) {
  return (
    <label className="flex items-center gap-2 text-xs text-muted">
      {label}
      <select
        value={value}
        onChange={(e) => onChange(e.target.value)}
        className="rounded-md border border-line-strong bg-surface-2 px-2 py-1 font-mono text-xs text-foreground transition-colors hover:border-muted"
      >
        {children}
      </select>
    </label>
  );
}
