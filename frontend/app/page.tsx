import Link from "next/link";
import { Suspense } from "react";

import { SessionList, SessionListSkeleton } from "@/components/home/session-list";

export default function Home() {
  return (
    <main className="mx-auto w-full max-w-4xl flex-1 px-6 py-12">
      <header>
        <div className="flex items-baseline justify-between">
          <p className="font-mono text-xs uppercase tracking-[0.2em] text-accent">Pit Wall</p>
          <Link href="/engenharia" className="text-sm text-muted hover:text-foreground">
            Engenharia →
          </Link>
        </div>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">Escolha uma corrida</h1>
        <p className="mt-2 max-w-xl text-muted">
          Cada replay roda numa sala própria: o backend reproduz os eventos no tempo da corrida e o painel recebe
          as atualizações em tempo real.
        </p>
      </header>
      <Suspense fallback={<SessionListSkeleton />}>
        <SessionList />
      </Suspense>
    </main>
  );
}
