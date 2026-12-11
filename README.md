<div align="center">

# Pit Wall

**Painel de telemetria de corrida em tempo real: escolha uma corrida de 2023 para cá e assista de novo como se fosse ao vivo, com classificação, mapa animado, estratégia de pneus e telemetria do piloto.**

[![CI](https://github.com/ArthurCoode/PitWalll/actions/workflows/ci.yml/badge.svg)](https://github.com/ArthurCoode/PitWalll/actions/workflows/ci.yml)

Java 25 · Spring Boot 4 · Redis Streams · TimescaleDB · WebSocket · Next.js 16 · React 19 · TypeScript · Docker

<img src="docs/images/sala.jpg" alt="Sala de replay do Pit Wall em Interlagos 2025, volta 30: classificação com gaps, pneus, ritmo, degradação e setores ao lado do mapa da pista com os carros orientados pela direção" width="900">

</div>

---

## Sumário

1. [O que é o Pit Wall](#1-o-que-é-o-pit-wall)
2. [Destaques](#2-destaques)
3. [Telas](#3-telas)
4. [Arquitetura](#4-arquitetura)
5. [Como uma corrida acontece](#5-como-uma-corrida-acontece)
6. [Métricas e insights](#6-métricas-e-insights)
7. [Stack](#7-stack)
8. [Como rodar](#8-como-rodar)
9. [Testes](#9-testes)
10. [CI](#10-ci)
11. [Variáveis de ambiente](#11-variáveis-de-ambiente)
12. [Estrutura do repositório](#12-estrutura-do-repositório)
13. [Limitações conhecidas](#13-limitações-conhecidas)
14. [Histórico do projeto](#14-histórico-do-projeto)

---

## 1. O que é o Pit Wall

O nome vem do muro de boxes, onde os engenheiros acompanham a corrida em várias telas: posições, gaps, pneus,
ritmo e quando parar. O Pit Wall reúne isso num painel só e reproduz corridas reais **no tempo da prova**, com o
relógio andando a 1x, 2x, 5x ou 10x.

Os dados vêm da [OpenF1](https://openf1.org). O histórico (2023 em diante) é gratuito, mas o ao vivo é pago. Por
isso o **replay é o coração do sistema**, não um extra: cada corrida é importada uma vez para o banco e depois
reproduzida como um fluxo de eventos, pelo mesmo caminho (Redis Streams, processador, WebSocket) que um feed ao
vivo usaria.

Cada replay abre uma **sala** própria, com seu relógio. Várias salas rodam ao mesmo tempo, e quem entra no meio
recebe o estado completo da corrida naquele instante.

> [!IMPORTANT]
> **Projeto de estudo e portfólio.** O Pit Wall não está publicado em nenhum servidor: é para clonar e rodar.
> Projeto não oficial, sem afiliação com a Fórmula 1, a FIA ou suas empresas. Sem logos oficiais; as cores das
> equipes vêm da API como dado.

## 2. Destaques

|                                     |                                                                                                                                                                                                                                       |
| ----------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| **Relógio virtual testável**        | `tempo_virtual = início + (agora − início_do_replay) × velocidade`. O motor recebe um `java.time.Clock`; nos testes, um relógio controlado avança os ticks à mão, sem `sleep` e sem teste intermitente.                                  |
| **Nenhum evento sai duas vezes**    | Cada tick lê o intervalo `(cursor, tempo_virtual]`, semiaberto à esquerda. Uma única consulta `UNION ALL` monta os eventos em JSON no próprio banco, com ordem total. Pausas longas são lidas em trechos de no máximo 5 s de corrida.  |
| **Estado atômico e idempotente**    | Um consumidor por sala lê até 500 eventos, aplica tudo em memória e grava numa só transação `MULTI/EXEC`: estado + atualizações + `XACK`. Evento com ID já aplicado é ignorado.                                                        |
| **Snapshot sem buraco**             | O cliente é registrado como "aguardando snapshot" antes de o snapshot ser lido. Os deltas que chegam nesse meio-tempo ficam guardados e só saem os com `seq` maior. A primeira mensagem de toda conexão é sempre o `SNAPSHOT`.         |
| **Pular para qualquer volta**       | O SEEK reconstrói o estado em memória a partir do histórico (sem as posições do mapa, ~80% das linhas) e publica um snapshot com época nova. Mensagens da época anterior são descartadas. Volta 71 de Interlagos em ~0,4 s.          |
| **Mapa sem teleporte**              | As posições chegam a cada 250 ms com **todas** as amostras do intervalo; o navegador interpola entre amostras consecutivas fora do React, com `requestAnimationFrame`. A 10x, 95% das posições ficam a menos de 1 m do traçado.       |
| **Métricas que a API não entrega**  | Ritmo, degradação do pneu por Theil–Sen corrigida pelo combustível, janela de pit, ameaça de undercut, perda no pit e projeção de onde o piloto volta. Tudo em classes puras de domínio, sem Spring nem Redis.                         |
| **Regra calibrada com corrida real** | A ameaça de undercut foi ajustada contra Interlagos 2025 rodando a corrida inteira pelo estado da corrida, com a precisão medida e documentada (ver [seção 6](#6-métricas-e-insights)).                                               |
| **Importador que respeita a API**   | Rate limit de janela deslizante (3 req/s e 30 req/min), retry com backoff para 429 e 5xx, janelas de 15 min nos endpoints pesados e retomada de onde parou. Rodar de novo não duplica nada.                                          |
| **O sistema por dentro**            | Página `/engenharia` com eventos publicados e processados por segundo, atraso dos consumidores, conexões, salas e p95 do lote, ao vivo. Logs em JSON com `roomId` e `sessionKey` em cada linha no perfil `prod`.                      |

## 3. Telas

<table>
  <tr>
    <td colspan="2"><img src="docs/images/landing.jpg" alt="Página inicial: título 'A parede de box, em tempo real' ao lado do traçado de Interlagos com três pontos dando a volta"></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><b>Página inicial</b>: landing com o traçado real de Interlagos e o catálogo de corridas por temporada</td>
  </tr>
  <tr>
    <td><img src="docs/images/telemetria.jpg" alt="Telemetria da volta: delta de tempo, velocidade, acelerador e freio de dois pilotos sobrepostos, com os minissetores pintados na pista"></td>
    <td><img src="docs/images/estrategia.jpg" alt="Estratégia de pneus: barras de stint de cada piloto até a volta 31, coloridas por composto"></td>
  </tr>
  <tr>
    <td align="center"><b>Telemetria do piloto</b>: comparação de duas voltas e minissetores</td>
    <td align="center"><b>Estratégia de pneus</b>: stints de todo o grid até a volta atual</td>
  </tr>
  <tr>
    <td colspan="2"><img src="docs/images/engenharia.jpg" alt="Página de engenharia: eventos publicados e processados por segundo, atraso dos processadores, conexões WebSocket, salas abertas e p95 do lote"></td>
  </tr>
  <tr>
    <td colspan="2" align="center"><b>Engenharia</b>: métricas do sistema ao vivo</td>
  </tr>
</table>

## 4. Arquitetura

```mermaid
flowchart LR
    OF[(OpenF1 API)] -->|HTTP, com rate limit| IMP[Importador]
    IMP -->|dados brutos| TS[(TimescaleDB)]

    TS -->|lê em ordem cronológica| RE[Motor de Replay<br/>relógio virtual]
    RE -->|publica eventos| RS1[[Redis Stream<br/>pitwall:events:sala]]

    RS1 --> PROC[Processador<br/>consumer group]
    PROC -->|estado atual| RSTATE[(Redis<br/>estado da corrida)]
    PROC -->|publica atualizações| RS2[[Redis Stream<br/>pitwall:updates:sala]]

    RS2 --> GW[Gateway WebSocket]
    GW <-->|WebSocket| FE[Frontend Next.js]
    FE -->|REST: sessões, histórico| API[API REST]
    API --> TS
    API --> RSTATE
```

**Monólito modular.** Um único deploy do Spring Boot, dividido em módulos com fronteiras claras: `ingestion`,
`replay`, `processing`, `domain`, `realtime`, `api` e `shared`. O `domain` não depende de Spring nem de Redis, e
os módulos conversam por interfaces (o processamento lê o histórico por `shared.RaceHistory`, implementada no
replay) e por eventos da aplicação (`RoomOpened`, `RoomClosed`). Separar em serviços depois é trocar esses avisos
por streams de controle.

**Decisões técnicas** (detalhes em [`docs/plano.md`](docs/plano.md) e [`docs/decisoes/`](docs/decisoes/)):

- **Redis Streams em vez de Kafka:** consumer groups, ACK e pendentes resolvem o problema com uma peça a menos para
  operar. Todo `XADD` usa `MAXLEN ~ N`, e os streams são apagados quando a sala fecha.
- **TimescaleDB:** as posições e a telemetria são séries temporais (~590 mil linhas por endpoint numa corrida). As
  hypertables particionam por tempo, e o replay lê janelas de 1 s em ~0,08 ms.
- **WebSocket puro em vez de STOMP ou SSE:** o canal precisa dos dois sentidos (comandos de replay) e o contrato
  de mensagens é pequeno ([ADR 0004](docs/decisoes/0004-websocket-puro.md)).
- **Virtual threads (Java 25):** uma por sala e uma por import. Quase todo o tempo é espera (rede, rate limit,
  relógio), e desde o Java 24 o `synchronized` não prende mais a thread de plataforma.

## 5. Como uma corrida acontece

1. **Importar.** `POST /api/admin/imports` cria um job que baixa a sessão da OpenF1: pilotos, voltas, stints,
   paradas, direção de prova, clima e posição; depois `intervals`, `location` e `car_data` em janelas de 15 min. O
   job guarda o passo e o cursor em `import_jobs`; se o processo cair, o próximo import continua dali.
2. **Abrir a sala.** `POST /api/rooms` cria a sala com seu relógio, 5 min antes da largada (para o grid se formar),
   e publica o estado de partida: última posição, intervalo e clima até aquele instante.
3. **Reproduzir.** A cada 100 ms o motor calcula o tempo virtual, lê os eventos até ali e publica em
   `pitwall:events:{sala}` com pipelining.
4. **Processar.** O consumidor da sala aplica os eventos ao estado da corrida, recalcula as métricas e grava tudo
   numa transação, com um `seq` crescente em cada atualização.
5. **Transmitir.** O gateway lê `pitwall:updates:{sala}` uma vez por sala e repassa a todos os navegadores: primeiro
   o `SNAPSHOT`, depois só os campos que mudaram (`DRIVER_UPDATE` é um delta).
6. **Controlar.** `PLAY`, `PAUSE`, `SPEED` e `SEEK` chegam pelo WebSocket ou pelo REST. Cliente lento (mais de 5 s
   por envio ou 1 MB de buffer) é desconectado e reconecta recebendo um snapshot novo.

```json
{ "cmd": "SPEED", "value": 5 }
{ "cmd": "SEEK", "lap": 40 }
```

**Medição do SEEK** (Interlagos 2025, máquina local, do comando até o estado novo):

| Destino        | Eventos reprocessados | Tempo                            |
| -------------- | --------------------- | -------------------------------- |
| Volta 10       | 3.614                 | 113 ms                           |
| Volta 30       | 11.241                | 147 ms                           |
| Volta 50       | 18.691                | 618 ms a frio · 275 ms a quente  |
| Volta 71 (fim) | 26.198                | 441 ms                           |

Com isso, snapshots a cada N voltas não foram necessários.

## 6. Métricas e insights

| Métrica                 | Como é calculada                                                                                                                          |
| ----------------------- | ----------------------------------------------------------------------------------------------------------------------------------------- |
| **Ritmo recente**       | Média das últimas 5 voltas representativas (fora a volta 1, as de entrada e saída dos boxes e as que encostam em SC, VSC ou bandeira vermelha) |
| **Degradação do pneu**  | Inclinação de Theil–Sen do tempo de volta corrigido pelo combustível (0,04 s/volta) pela idade do pneu: uma volta lenta por tráfego não arrasta a reta |
| **Janela de pit**       | Abre quando a perda acumulada `d · a(a+1)/2` supera o custo de uma parada naquela corrida                                                 |
| **Perda no pit**        | Volta de entrada + volta de saída − 2 × a mediana das voltas limpas do piloto; mediana entre as paradas da corrida                          |
| **Se parar nesta volta** | Gap atual + perda estimada, comparado com o gap dos outros carros: em que posição o piloto volta                                          |
| **Ameaça de undercut**  | Carro de trás a até 3 s, pneu com 10+ voltas, janela de pit aberta, degradação maior que a do carro da frente e 10+ voltas para o fim     |
| **Abandono**            | Carro que fica 3+ voltas atrás do líder em voltas completadas, descontando as voltas de atraso                                            |

**Precisão, sem enfeite:** em Interlagos 2025 a regra de undercut gerou 14 alertas. Em 3 o carro de trás parou
primeiro em até 5 voltas, e em 2 saiu à frente (SAI sobre ALB e ALO sobre HUL). A regra aponta uma oportunidade
pelos números; a equipe decide também por tráfego e pelos pneus disponíveis, que a OpenF1 não informa. A detecção
de abandono acerta exatamente BOR, LEC e HAM, sem falso positivo.

A telemetria do piloto (velocidade, acelerador, freio, marcha e DRS) é buscada por REST, uma volta por vez, e
calculada no navegador: distância integrada da velocidade, delta entre duas voltas alinhado pela fração percorrida
e 24 minissetores. Temperaturas, pressões, combustível e bateria são dados privados das equipes e não aparecem.

## 7. Stack

| Camada          | Tecnologias                                                                         |
| --------------- | ----------------------------------------------------------------------------------- |
| Backend         | Java 25, Spring Boot 4 (Web MVC, WebSocket, Data Redis, JDBC), Flyway, virtual threads |
| Dados           | TimescaleDB 2.32 (PostgreSQL 18), Redis 8 (Streams e hashes)                        |
| Frontend        | Next.js 16 (App Router), React 19, TypeScript, Tailwind CSS 4, Zustand, SVG puro    |
| Observabilidade | Spring Boot Actuator, Micrometer, Prometheus, logs ECS em JSON                      |
| Testes          | JUnit 5, AssertJ, Testcontainers, WireMock, Vitest                                  |
| Infra           | Docker Compose, GitHub Actions                                                      |

## 8. Como rodar

### Pré-requisitos

Docker, JDK 25 e Node.js 20.9 ou mais novo. Portas usadas no host: TimescaleDB **5442**, Redis **6389**,
backend **8090** e frontend **3001**.

### Subindo

```bash
# 1. TimescaleDB + Redis
docker compose up -d

# 2. Backend (aplica as migrations automaticamente)
cd backend && PITWALL_ADMIN_TOKEN=um-token-local ./mvnw spring-boot:run
# Windows (PowerShell): $env:PITWALL_ADMIN_TOKEN="um-token-local"; .\mvnw.cmd spring-boot:run
curl localhost:8090/actuator/health          # {"status":"UP",...}

# 3. Frontend, em outro terminal
cd frontend && npm install && npm run dev    # http://localhost:3001
```

### Importando uma corrida

O banco começa vazio. Cada corrida leva cerca de 3 minutos para importar (por causa do rate limit da OpenF1) e
ocupa cerca de 150 MB:

```bash
# 9869 = corrida de Interlagos 2025
curl -X POST localhost:8090/api/admin/imports \
  -H "Content-Type: application/json" -H "X-Admin-Token: um-token-local" \
  -d '{"sessionKey":9869}'

# acompanhar pelo id devolvido
curl localhost:8090/api/admin/imports/<id> -H "X-Admin-Token: um-token-local"
```

Os `session_key` das corridas estão em `https://api.openf1.org/v1/sessions?year=2025&session_name=Race`. Assim que
o import termina, a corrida aparece na página inicial com o botão **Assistir replay**.

## 9. Testes

```bash
cd backend && ./mvnw verify                          # unitários e integração (Testcontainers: precisa de Docker)
cd frontend && npm run lint && npm test && npm run build
```

| Tipo                       | O quê                                                                                          |
| -------------------------- | ---------------------------------------------------------------------------------------------- |
| **Domínio**                | Ritmo, degradação, janela de pit, undercut, perda no pit, relógio virtual                       |
| **Integração**             | Import em banco real, replay e consumo no Redis Streams, SEEK, gateway WebSocket (Testcontainers) |
| **Contrato HTTP**          | Cliente da OpenF1 com respostas simuladas: 429 com `Retry-After`, 503, 404 e 400 (WireMock)     |
| **Propriedade do SEEK**    | Pular para um instante dá o mesmo estado (pilotos, pista e feed) que tocar até ele             |
| **Frontend**               | Aplicação de deltas, interpolação do mapa, telemetria, estratégia e tradução da direção de prova (Vitest) |

São 28 classes de teste no backend e 51 testes no frontend. Os testes nunca chamam a OpenF1 de verdade. As imagens
do `docker-compose.yml` e do `TestcontainersConfiguration.java` são as mesmas.

## 10. CI

O workflow [`ci.yml`](.github/workflows/ci.yml) roda a cada push e pull request, em dois jobs:

- **backend:** JDK 25, cache do Maven e `./mvnw verify` com Testcontainers;
- **frontend:** `npm ci`, lint, testes e build.

## 11. Variáveis de ambiente

Os valores padrão servem só para o ambiente local. Modelo em [`.env.example`](.env.example) e
[`frontend/.env.example`](frontend/.env.example).

| Variável                  | Padrão                                          | Para que serve                                                  |
| ------------------------- | ----------------------------------------------- | --------------------------------------------------------------- |
| `DB_URL`                  | `jdbc:postgresql://localhost:5442/pitwall?...`  | Conexão com o TimescaleDB                                       |
| `DB_USER` / `DB_PASSWORD` | `pitwall` / `pitwall`                           | Credenciais do banco                                            |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6389`                          | Redis                                                           |
| `SERVER_PORT`             | `8090`                                          | Porta do backend                                                |
| `PITWALL_ADMIN_TOKEN`     | vazio                                           | Header `X-Admin-Token` das rotas `/api/admin/**`; sem ele, elas ficam desabilitadas |
| `PITWALL_ALLOWED_ORIGINS` | `http://localhost:3001`                         | Origens que podem abrir o WebSocket                             |
| `BACKEND_URL`             | `http://localhost:8090`                         | Frontend: backend visto pelo servidor do Next (rewrites de `/api`) |
| `NEXT_PUBLIC_WS_URL`      | `ws://<host da página>:8090`                    | Frontend: WebSocket visto pelo navegador                        |

## 12. Estrutura do repositório

```
├── backend/
│   └── src/main/java/dev/arthur/pitwall/
│       ├── ingestion/    ← cliente da OpenF1, rate limiter, importador com retomada
│       ├── replay/       ← relógio virtual, salas, motor, SEEK
│       ├── processing/   ← consumidor por sala, estado da corrida
│       ├── domain/       ← cálculos puros (ritmo, degradação, pit, undercut)
│       ├── realtime/     ← gateway WebSocket, snapshot e deltas
│       ├── api/          ← REST: sessões, salas, admin, engenharia
│       └── shared/       ← contratos de eventos, métricas
│   └── src/main/resources/db/migration/   ← Flyway
├── frontend/
│   ├── app/              ← página inicial, /salas/[roomId], /engenharia
│   ├── components/       ← classificação, mapa, feed, análise, gráficos
│   └── lib/              ← store, reducer, socket, interpolação, telemetria, estratégia
├── docs/
│   ├── plano.md          ← documento de projeto (arquitetura, contratos, fases)
│   ├── decisoes/         ← ADRs
│   └── images/           ← imagens deste README
├── docker-compose.yml    ← TimescaleDB + Redis local
└── .github/workflows/ci.yml
```

## 13. Limitações conhecidas

- **Sem ao vivo.** O tempo real da OpenF1 é pago; o projeto reproduz corridas passadas. Um modo ao vivo entraria
  no lugar do motor de replay, publicando nos mesmos streams.
- **Sem deploy.** Não há Dockerfile de produção nem servidor publicado: é para rodar localmente.
- **Importar leva tempo e espaço.** Cerca de 3 minutos e 150 MB por corrida, por causa do rate limit e do volume de
  `location` e `car_data`.
- **As salas vivem na memória de uma instância.** Se o processo cair, o motor e a sala caem juntos; a recuperação
  por pendentes do Redis passa a importar de verdade quando o processamento virar um serviço separado.
- **Telemetria limitada pela fonte:** cerca de 4 amostras por segundo e freio só ligado ou desligado.
- **Insights são regras explicáveis, não previsões.** A OpenF1 não informa quais jogos de pneu cada piloto ainda
  tem, nem a estratégia das equipes.
- Testado no Chrome em desktop; outros navegadores e celulares não foram verificados.

## 14. Histórico do projeto

| Fase                         | Entregas                                                                                                     |
| ---------------------------- | ------------------------------------------------------------------------------------------------------------ |
| 0. Fundação                  | Monorepo, Spring Boot e Next.js, Docker Compose com TimescaleDB e Redis, Flyway, CI                          |
| 1. Importador                | Cliente da OpenF1, rate limit de janela deslizante, retry com backoff, janelas de tempo, retomada            |
| 2. Motor de replay           | Relógio virtual, leitura em lotes ordenada, publicação no Redis Streams, PLAY, PAUSE e SPEED                 |
| 3. Processamento             | Consumer group, ACK e pendentes, estado da corrida, ritmo e degradação                                       |
| 4. Tempo real e painel       | Gateway WebSocket com snapshot e deltas, seleção de corrida, classificação ao vivo, controles                |
| 5. Mapa animado              | Contorno da pista, posições a cada 250 ms, interpolação, foco no piloto                                      |
| 6. Insights                  | Janela de pit, ameaça de undercut calibrada, abandonos, feed da direção de prova                             |
| 7. Salas e SEEK              | Várias salas simultâneas, SEEK por reprocessamento com época, pulo pela barra de progresso                   |
| 8. Observabilidade           | Métricas customizadas, logs JSON, página `/engenharia`                                                       |
| 9. Telemetria e estratégia   | Telemetria por volta, comparação de pilotos, estratégia de pneus, perda no pit, evolução dos gaps, setores   |
| 10. Portfólio                | Landing com catálogo por temporada, este README                                                              |

---

<div align="center">

Feito por **Arthur Marques** ([@ArthurCoode](https://github.com/ArthurCoode)) como projeto de estudo de sistemas
orientados a eventos e tempo real. Dados de corrida via [OpenF1](https://openf1.org).

</div>
