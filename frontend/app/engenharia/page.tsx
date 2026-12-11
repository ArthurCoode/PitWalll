import type { Metadata } from "next";
import Link from "next/link";

import { EngineeringDashboard } from "@/components/engineering/dashboard";

export const metadata: Metadata = {
  title: "Engenharia · Pit Wall",
  description: "O sistema por dentro: eventos por segundo, atraso dos processadores, conexões e salas, ao vivo.",
};

export default function EngineeringPage() {
  return (
    <main className="mx-auto w-full max-w-6xl flex-1 px-6 py-12">
      <header>
        <Link href="/" className="font-mono text-xs uppercase tracking-[0.2em] text-accent">
          Pit Wall
        </Link>
        <h1 className="mt-2 text-3xl font-semibold tracking-tight">Engenharia</h1>
        <p className="mt-2 max-w-2xl text-muted">
          O sistema por dentro: quantos eventos o replay publica e os processadores consomem por segundo, quanto eles
          estão atrasados, e quantas salas e navegadores estão conectados. Abra um replay em outra aba e veja os
          números mudarem.
        </p>
      </header>
      <EngineeringDashboard />
    </main>
  );
}
