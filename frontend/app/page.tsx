import Link from "next/link";
import { Suspense } from "react";

import { HeroTrack } from "@/components/home/hero-track";
import { CatalogStats, SessionList, SessionListSkeleton } from "@/components/home/session-list";

const features = [
  {
    title: "Classificação ao vivo",
    text: "Posições, gap para o líder e intervalo para o carro da frente, atualizados por deltas pelo WebSocket.",
  },
  {
    title: "Mapa animado",
    text: "Cada carro na pista com posições agrupadas a cada 250 ms e interpolação suave. Clique num carro para segui-lo.",
  },
  {
    title: "Estratégia e pneus",
    text: "Stints, degradação por regressão, janela de pit, ameaça de undercut e onde o piloto volta se parar agora.",
  },
  {
    title: "Telemetria do piloto",
    text: "Velocidade, acelerador, freio e marcha volta a volta, com comparação entre dois pilotos e minissetores.",
  },
  {
    title: "Direção de prova",
    text: "Bandeiras, safety car e penalidades traduzidos, no momento em que aconteceram na corrida.",
  },
  {
    title: "Controle do tempo",
    text: "Play, pausa, replay acelerado e pulo para qualquer volta, com o estado reconstruído a partir do histórico.",
  },
];

const steps = [
  { n: "01", title: "Importar", text: "Baixa a sessão da OpenF1 uma vez, respeitando o rate limit, e guarda no TimescaleDB." },
  { n: "02", title: "Reproduzir", text: "Um relógio virtual por sala lê os eventos em ordem e publica no Redis Streams." },
  { n: "03", title: "Processar", text: "Um consumidor por sala monta o estado da corrida e calcula ritmo, degradação e gaps." },
  { n: "04", title: "Transmitir", text: "O gateway envia um snapshot e depois só as mudanças para cada navegador." },
];

const stack = ["Java 25", "Spring Boot 4", "Redis Streams", "TimescaleDB", "WebSocket", "Next.js", "TypeScript", "Docker"];

export default function Home() {
  return (
    <div className="flex flex-1 flex-col">
      <header className="border-b border-line">
        <nav className="mx-auto flex w-full max-w-6xl items-center justify-between px-6 py-4">
          <Link href="/" className="font-mono text-xs uppercase tracking-[0.2em] text-accent">
            Pit Wall
          </Link>
          <div className="flex items-center gap-6 text-sm text-muted">
            <a href="#como-funciona" className="hidden hover:text-foreground sm:inline">
              Como funciona
            </a>
            <a href="#corridas" className="hover:text-foreground">
              Corridas
            </a>
            <Link href="/engenharia" className="hover:text-foreground">
              Engenharia
            </Link>
          </div>
        </nav>
      </header>

      <main className="mx-auto w-full max-w-6xl flex-1 px-6">
        <section className="grid items-center gap-10 py-16 md:grid-cols-[1.1fr_1fr] md:py-24">
          <div className="rise">
            <p className="font-mono text-xs uppercase tracking-[0.2em] text-muted">Telemetria de corrida · replay</p>
            <h1 className="mt-4 text-4xl font-semibold leading-tight tracking-tight text-balance sm:text-5xl">
              A parede de box, em tempo real.
            </h1>
            <p className="mt-5 max-w-lg text-lg text-muted text-pretty">
              Escolha uma corrida de 2023 para cá e assista de novo como se fosse ao vivo: classificação, mapa,
              pneus, estratégia e telemetria, no ritmo da prova.
            </p>
            <div className="mt-8 flex flex-wrap items-center gap-3">
              <a
                href="#corridas"
                className="rounded-md bg-accent px-5 py-2.5 text-sm font-medium text-background transition-opacity hover:opacity-90"
              >
                Escolher uma corrida
              </a>
              <Link
                href="/engenharia"
                className="rounded-md border border-line-strong px-5 py-2.5 text-sm font-medium transition-colors hover:bg-surface-2"
              >
                Ver o sistema por dentro
              </Link>
            </div>
          </div>
          <Suspense fallback={<div className="aspect-[4/3] rounded-xl border border-line bg-surface" />}>
            <HeroTrack />
          </Suspense>
        </section>

        <Suspense fallback={<div className="h-[88px] rounded-xl border border-line bg-surface" />}>
          <CatalogStats />
        </Suspense>

        <section className="py-20">
          <h2 className="text-2xl font-semibold tracking-tight">O que tem no painel</h2>
          <p className="mt-2 max-w-2xl text-muted">
            Tudo o que um engenheiro de pista acompanha durante a corrida, numa tela só.
          </p>
          <ul className="mt-8 grid gap-px overflow-hidden rounded-xl border border-line bg-line sm:grid-cols-2 lg:grid-cols-3">
            {features.map((f) => (
              <li key={f.title} className="bg-surface p-6">
                <h3 className="font-medium">{f.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-muted">{f.text}</p>
              </li>
            ))}
          </ul>
        </section>

        <section id="como-funciona" className="scroll-mt-8 border-t border-line py-20">
          <h2 className="text-2xl font-semibold tracking-tight">Como funciona</h2>
          <p className="mt-2 max-w-2xl text-muted">
            O ao vivo da OpenF1 é pago, então o replay é o coração do sistema: os dados históricos são importados
            uma vez e reproduzidos como um fluxo de eventos, com o mesmo caminho que um feed ao vivo usaria.
          </p>
          <ol className="mt-8 grid gap-6 sm:grid-cols-2 lg:grid-cols-4">
            {steps.map((s) => (
              <li key={s.n} className="border-l border-line-strong pl-4">
                <p className="font-mono text-xs text-accent">{s.n}</p>
                <h3 className="mt-1 font-medium">{s.title}</h3>
                <p className="mt-2 text-sm leading-relaxed text-muted">{s.text}</p>
              </li>
            ))}
          </ol>
          <ul className="mt-10 flex flex-wrap gap-2">
            {stack.map((t) => (
              <li key={t} className="rounded-full border border-line px-3 py-1 font-mono text-xs text-muted">
                {t}
              </li>
            ))}
          </ul>
        </section>

        <section id="corridas" className="scroll-mt-8 border-t border-line py-20">
          <h2 className="text-2xl font-semibold tracking-tight">Corridas</h2>
          <p className="mt-2 max-w-2xl text-muted">
            Cada replay abre uma sala própria, já tocando a 5x. Dá para pausar, mudar a velocidade e pular de volta.
          </p>
          <Suspense fallback={<SessionListSkeleton />}>
            <SessionList />
          </Suspense>
        </section>
      </main>

      <footer className="border-t border-line">
        <p className="mx-auto w-full max-w-6xl px-6 py-8 text-sm text-muted">
          Projeto não oficial, sem afiliação com a Fórmula 1, a FIA ou suas empresas. Dados de corrida via{" "}
          <a href="https://openf1.org" className="text-foreground hover:underline">
            OpenF1
          </a>
          .
        </p>
      </footer>
    </div>
  );
}
