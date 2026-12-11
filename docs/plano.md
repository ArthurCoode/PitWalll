# Pit Wall — Telemetria de corrida em tempo real

> Documento de projeto: visão, arquitetura, decisões técnicas e plano de execução em fases.
> Autor: Arthur Vilasboas Marques · Status: Fase 0 (fundação) · Dez/2026
>
> Este é o documento de projeto, escrito para quem desenvolve. O `README.md` da raiz é a vitrine do projeto (ver seção 14).

---

## 1. Visão

O **Pit Wall** é um painel de telemetria de corrida de formula 1 em tempo real, inspirado no muro de boxes das equipes, onde engenheiros acompanham cada carro durante a prova.

Na tela, o usuário vê:

- a **classificação ao vivo**, com gaps, intervalos, pneu atual e idade do pneu;
- um **mapa da pista** com os carros se movendo;
- **análises calculadas pelo próprio sistema**, como ritmo recente, degradação do pneu e janela provável de pit stop;
- **mensagens da direção de prova** (bandeiras, safety car) e clima.

Tudo isso pode ser reproduzido em **modo replay**, que "toca" qualquer corrida desde 2023 como se fosse ao vivo, na velocidade que o usuário escolher (1x, 2x, 5x, 10x).
 

### Objetivo do projeto

Projeto de **portfólio**. O objetivo é demonstrar, num projeto só:

| Competência | Onde aparece |
|---|---|
| Java moderno + Spring Boot | Todo o backend |
| Sistemas orientados a eventos | Redis Streams, produtores, consumidores, consumer groups |
| Tempo real | WebSocket do backend até o navegador |
| Séries temporais | TimescaleDB, agregações por tempo |
| Engenharia de dados | Importação com rate limit, paginação, idempotência |
| Frontend de alto impacto visual | Next.js, mapa animado, atualização ao vivo |
| Qualidade | Testes unitários, Testcontainers, CI, observabilidade |
| Deploy | Docker Compose, VPS, URL pública |
 

### O que o projeto NÃO é

- Não é um produto comercial (pelo menos não na v1).
- Não usa IA. Todas as análises são cálculo e estatística, de propósito, para mostrar fundamento.
- Não usa marcas registradas. "F1", "Formula 1" e logos de equipes **não aparecem no nome nem na identidade visual**. Ver a seção 13.

---

## 2. Fonte de dados: OpenF1

A **OpenF1** (openf1.org) é uma API não oficial e open source com dados de corrida em JSON.
 

### O que é gratuito e o que é pago

| | Acesso |
|---|---|
| **Dados históricos (2023 em diante)** | Gratuitos, sem autenticação |
| **Dados ao vivo durante a sessão** | Pagos (plano de apoiador, com REST, MQTT e WebSocket) |
| **Limite do plano gratuito** | Cerca de 3 requisições/segundo e 30/minuto (confirme na documentação ao começar) |

**Essa é a decisão de arquitetura mais importante do projeto:** como o ao vivo é pago, o **modo replay é o coração do sistema**, não um extra. O backend é construído em torno de uma *fonte de eventos* abstrata, e o replay é a primeira implementação dela. Se no futuro você assinar o ao vivo, basta criar uma segunda implementação (`LiveSource`) sem mexer no resto. Esse é o princípio aberto/fechado do SOLID na prática.
 

### Endpoints que vamos usar

| Endpoint | O que traz | Uso no Pit Wall |
|---|---|---|
| `/v1/meetings` | Fins de semana de GP | Lista de eventos para escolher |
| `/v1/sessions` | Treinos, quali, corrida (`session_key`) | Escolher a sessão do replay |
| `/v1/drivers` | Pilotos, número, equipe, cor da equipe | Nomes e cores no painel |
| `/v1/laps` | Tempo de cada volta e de cada setor | Ritmo, melhor volta, degradação |
| `/v1/intervals` | Gap para o líder e intervalo para o carro da frente | Classificação ao vivo |
| `/v1/position` | Posição de cada piloto ao longo do tempo | Classificação ao vivo |
| `/v1/location` | Coordenadas x, y, z do carro na pista | Mapa animado |
| `/v1/stints` | Composto de pneu e volta inicial/final de cada stint | Pneu atual, idade do pneu |
| `/v1/pit` | Pit stops e duração | Histórico de paradas |
| `/v1/race_control` | Bandeiras, safety car, penalidades | Feed da direção de prova |
| `/v1/weather` | Temperatura do ar e da pista, chuva | Painel de clima |
| `/v1/car_data` | Velocidade, RPM, marcha, acelerador, freio, DRS (~3,7 Hz) | Telemetria detalhada do piloto selecionado (fase avançada) |
 

### Volume de dados (para dimensionar)

`location` e `car_data` são os pesados. Uma corrida tem cerca de 2 horas, 20 a 22 carros (22 a partir de 2026) e aproximadamente 3,7 amostras por segundo:

```
2 h × 3600 s × 3,7 amostras × 22 carros ≈ 590 mil registros por endpoint
```

**Nunca fixe o número de carros no código.** Ele vem de `/drivers` para cada sessão.

Com o limite de 30 requisições/minuto, **não dá para buscar isso sob demanda a cada replay**. Por isso existe o **Importador** (seção 4.1): ele baixa a sessão uma vez, em janelas de tempo, respeitando o limite, e guarda tudo no nosso banco. A partir daí, o replay lê do banco local.

---

## 3. Arquitetura

### 3.1 Visão geral

```mermaid
flowchart LR
    OF[(OpenF1 API)] -->|HTTP, com rate limit| IMP[Importador]
    IMP -->|dados brutos| TS[(TimescaleDB)]
 
    TS -->|lê em ordem cronológica| RE[Motor de Replay<br/>relógio virtual]
    RE -->|publica eventos| RS1[[Redis Stream<br/>pitwall:events:sala]]
 
    RS1 --> PROC[Processadores<br/>consumer group]
    PROC -->|estado atual| RSTATE[(Redis<br/>estado da corrida)]
    PROC -->|métricas derivadas| TS
    PROC -->|publica atualizações| RS2[[Redis Stream<br/>pitwall:updates:sala]]
 
    RS2 --> GW[Gateway WebSocket]
    GW <-->|WebSocket| FE[Frontend Next.js]
    FE -->|REST: sessões, histórico| API[API REST]
    API --> TS
    API --> RSTATE
```

### 3.2 Por que um "monólito modular" e não microsserviços

O backend é **uma aplicação Spring Boot só**, dividida em módulos (pacotes) bem separados que **conversam por Redis Streams**, e não por chamadas diretas de método.

**Por quê:**

- Microsserviços de verdade trazem custo alto: vários deploys, vários repositórios ou pipelines, rede entre serviços e observabilidade distribuída. Para um dev sozinho, isso consome o tempo que deveria ir para as funcionalidades.
- Mas, como os módulos só se comunicam por streams, **qualquer um deles pode virar um serviço separado depois** sem reescrever lógica. Basta rodar o mesmo código em outro processo.
- Na entrevista, você consegue explicar a decisão e o caminho de evolução. Isso mostra mais maturidade do que ter microsserviços sem necessidade.

**Alternativa considerada:** microsserviços desde o início (ingestão, processamento e gateway separados). Foi descartada na v1 pelo custo operacional, e fica como evolução documentada.
 

### 3.3 Por que Redis Streams e não Kafka

| | Redis Streams | Kafka |
|---|---|---|
| Complexidade de setup | Um container, minutos | Broker + controller (KRaft), configuração maior |
| Consumer groups, ACK, reprocessamento | Sim | Sim |
| Retenção longa e throughput gigante | Limitado pela memória | Excelente |
| Custo no VPS | Baixo | Alto (consome bastante RAM) |
| Serve como cache/estado também | Sim | Não |

Para o volume do Pit Wall (dezenas a centenas de eventos por segundo por sala), o Redis Streams resolve com folga e já ensina os mesmos conceitos: produtor, consumidor, consumer group, ACK, mensagens pendentes e reprocessamento. **Migrar para Kafka** fica como evolução, e as interfaces do código devem permitir isso.
 

### 3.4 Por que TimescaleDB

É **PostgreSQL com uma extensão para séries temporais**. Você continua usando SQL e o Spring Data/JDBC normalmente, mas ganha:

- **hypertables**: tabelas particionadas automaticamente por tempo, ótimas para milhões de registros com timestamp;
- `time_bucket()`: agregações do tipo "média de velocidade a cada 10 segundos" numa linha de SQL;
- compressão de dados antigos.

**Seja honesto sobre o motivo.** O volume do Pit Wall é modesto: cerca de 1 milhão de linhas por corrida e poucos milhões no total. Um PostgreSQL puro com índice em `(session_key, driver_number, ts)` resolve isso bem, porque toda consulta filtra por sessão. O TimescaleDB foi escolhido para **praticar modelagem de séries temporais** (`time_bucket`, hypertables, compressão), não porque o Postgres puro "ficaria lento". Numa entrevista, o primeiro argumento se sustenta; o segundo é derrubado com uma pergunta.

**Alternativas:** PostgreSQL puro (suficiente para este volume, como dito acima) e InfluxDB (bom, mas é outra linguagem de consulta e não é relacional).
 

### 3.5 Por que WebSocket e não SSE

O servidor envia atualizações o tempo todo, e o cliente também envia comandos: play, pause, mudar velocidade, pular para a volta X. **WebSocket é bidirecional**, então cobre os dois sentidos numa conexão só.

**Alternativa:** Server-Sent Events (SSE) para os dados + REST para os comandos. É mais simples e passa melhor por proxies, mas seriam dois canais. Fica como opção se o WebSocket der problema no deploy.

**Decisão:** WebSocket puro, sem STOMP ([ADR 0004](decisoes/0004-websocket-puro.md)). A sala vem na URL (`/ws/rooms/{roomId}`), o protocolo é pequeno e o navegador usa a API nativa.

---

## 4. Módulos do backend

### 4.1 Importador (`ingestion`)

**Responsabilidade:** baixar uma sessão completa da OpenF1 e salvar os dados brutos no TimescaleDB.

**Como funciona:**

1. Recebe um `session_key` (ex.: a corrida de Interlagos 2025).
2. Busca os dados leves de uma vez: `drivers`, `laps`, `stints`, `pit`, `race_control`, `weather` e `position` (medido: cerca de 760 linhas por corrida, então é leve).
3. Busca os pesados (`intervals`, `location`, `car_data`) **em janelas de 15 minutos**, usando os filtros de data da API em intervalo semiaberto (`date>=início&date<fim`): janelas vizinhas não se sobrepõem nem deixam buracos. O intervalo importado vai de **60 min antes** do início oficial a **30 min depois** do fim, porque os dados começam antes da largada (saída dos boxes, volta de apresentação).
4. Respeita o rate limit com um limitador de **janela deslizante** próprio (`SlidingWindowRateLimiter`), com dois limites: 3 por segundo e 30 por minuto.
5. Em caso de erro 429 (too many requests), 5xx, timeout ou falha de rede, faz **retry com backoff exponencial**, respeitando o header `Retry-After`. Outros erros 4xx falham na hora.
6. Registra o progresso na tabela `import_jobs` (etapa atual e início da próxima janela) para **retomar de onde parou** se o processo cair.

**Por que janela deslizante, e não token bucket:** um token bucket de 30 fichas que começa cheio e repõe 0,5 ficha/s permite cerca de 55 requisições no primeiro minuto (as 30 da rajada mais a reposição). A OpenF1 limita "30 por minuto", e a janela deslizante (guardar o instante das últimas N requisições) garante isso em **qualquer** intervalo de 60 s.

**Particularidade da OpenF1:** consulta sem dados responde **404 com `"No results found."`**, não uma lista vazia. O cliente trata esse caso como lista vazia; qualquer outro 404 é erro.

**Volume medido** (Interlagos 2025): `location` de 15 min com todos os pilotos ≈ 69 mil registros (8,8 MB). Uma corrida inteira custa cerca de 50 requisições, ou 2 a 3 minutos de import respeitando o limite.

**Conceitos que você vai praticar:** idempotência (rodar o import duas vezes não duplica dados; use `ON CONFLICT DO NOTHING` com chave natural), rate limiting, retry, jobs retomáveis.

**Gatilho:** endpoint administrativo `POST /api/admin/imports {sessionKey}`, protegido pelo header `X-Admin-Token`. Responde `202 Accepted` e o import roda numa virtual thread; o progresso é consultado em `GET /api/admin/imports/{id}`. Se já existe import ativo da sessão, devolve o mesmo job; se o último falhou, retoma de onde parou. Ao iniciar, a aplicação retoma sozinha os jobs que ficaram `PENDING` ou `RUNNING`.
 

### 4.2 Motor de Replay (`replay`)

**Responsabilidade:** transformar dados históricos em um fluxo de eventos "ao vivo".

**O conceito central é o relógio virtual:**

```
tempo_virtual = inicio_da_sessao + (agora_real - inicio_do_replay) × velocidade
```

A cada *tick* (ex.: a cada 100 ms), o motor:

1. calcula o `tempo_virtual` atual;
2. busca no banco todos os eventos entre o tick anterior e o tempo virtual atual, em lotes (cursor ou paginação por timestamp, **nunca** carregando a corrida inteira na memória);
3. publica cada evento no stream `pitwall:events:{salaId}`, em ordem cronológica, usando **pipelining** (vários `XADD` numa ida ao Redis). A 10x, são centenas de eventos por segundo por sala.

**Testabilidade do relógio:** o motor recebe um `java.time.Clock` injetado, em vez de chamar `Instant.now()`. Nos testes, um relógio controlado avança os ticks manualmente. Sem isso, o teste de determinismo (seção 8) falha de forma intermitente.

**Streams com tamanho limitado:** todo `XADD` usa `MAXLEN ~ N`, e os streams e o estado da sala são apagados quando ela fecha (ou expiram por TTL quando ficam ociosos). A 10x, uma corrida passaria de 1 milhão de entradas no stream e encheria a memória de um VPS pequeno.

**Como foi implementado:**

- O replay começa **5 minutos antes** da largada oficial (`lead-in`), para o grid se formar, e termina no fim oficial da sessão.
- Cada tick lê o intervalo `(cursor, tempo_virtual]`, semiaberto à esquerda: o fim de um tick é o começo exclusivo do próximo, então nenhum evento sai duas vezes nem é pulado.
- Se o relógio avançou muito (pausa longa do processo, velocidade alta), a leitura é feita em trechos de no máximo **5 s de corrida** (`max-step`), o que limita a memória por tick.
- Uma única consulta `UNION ALL` transforma as tabelas em eventos e monta o payload em JSON no próprio banco. A ordem é total (`ts`, tipo, piloto), o que deixa o replay determinístico. Medido em Interlagos: 0,08 ms por janela de 1 s, usando o índice de tempo que o TimescaleDB cria em cada hypertable.
- `LAP_COMPLETED` usa `date_start + lap_duration`; `STINT_STARTED` usa o início da volta em que o stint começa.
- `car_data` ainda não entra no replay: só será publicado para o piloto em foco, na fase de telemetria detalhada.
- As salas vivem na memória da instância. Ao iniciar, a aplicação apaga os streams `pitwall:events:*` que sobraram de uma queda. Ao fechar uma sala, o loop para **antes** de o stream ser apagado; na ordem inversa, um último XADD recriaria o stream.

**Comandos suportados:**

| Comando | Efeito |
|---|---|
| `PLAY` / `PAUSE` | Congela ou retoma o relógio virtual |
| `SPEED {1,2,5,10}` | Muda o multiplicador sem pular eventos |
| `SEEK {volta ou timestamp}` | Pula para um ponto. Exige reconstruir o estado (ver abaixo) |

**O problema do SEEK (e por que ele é interessante):** se o usuário pula para a volta 40, o painel precisa mostrar o estado correto da volta 40, e não "o que aconteceu desde a volta 40". Existem duas soluções:

- **Reprocessar** todos os eventos do início até o ponto, rápido e sem enviar ao cliente. É simples, mas fica lento no fim da corrida.
- **Snapshots**: a cada N voltas, salvar o estado completo da corrida. O seek carrega o snapshot mais próximo anterior e reprocessa só a diferença. É o mesmo padrão de *event sourcing* usado em sistemas financeiros.

Recomendação: começar pelo reprocessamento e evoluir para snapshots numa fase própria. Isso dá uma ótima seção no README.

**Época (`epoch`):** a cada SEEK, a sala incrementa um contador `epoch`, e todo evento e toda mensagem para o cliente carregam esse número. Logo depois de um SEEK ainda existem, nos dois streams, eventos e deltas antigos a caminho. Processadores e clientes **descartam qualquer mensagem com `epoch` menor que o atual**. Sem isso, o painel mostra o estado da volta 40 e logo em seguida é sobrescrito por deltas velhos.

**Como o SEEK foi implementado (reprocessamento):**

- **Replay:** `seek` é `synchronized` com o tick. Incrementa a época, reposiciona relógio e cursor e publica **um único** evento `SEEK` (época nova, `ts` = destino, `from` = início da sala). Nenhum evento da época antiga sai depois do marcador. Play/pause e velocidade continuam como estavam; o destino é limitado ao intervalo do replay.
- **Alvo por volta:** o instante em que o líder completa a volta N−1, igual ao `ts` do `LAP_COMPLETED`. O `date_start` da volta N não serve: na OpenF1 ele vem alguns décimos antes do fim calculado da anterior, e o líder apareceria uma volta atrás (achado na medição).
- **Processamento:** ao ler o marcador, cria um estado novo na época nova e o reconstrói **em memória**, com o histórico lido direto do banco: estado de partida + eventos até o destino, **sem LOCATION** (~80% das linhas, e não fazem parte do estado). Passar isso pelo Redis seriam ~25 mil XADDs. Recalcula as métricas a cada 5 s de corrida no caminho, então o feed e os insights batem com os de quem tocou até ali.
- **Publicação:** numa só transação MULTI, apaga e regrava o hash da sala e publica um `SNAPSHOT` no stream de atualizações. O gateway não muda: o snapshot passa como uma mensagem com `seq` maior.
- **Fronteira entre módulos:** o processamento lê o histórico pela interface `shared.RaceHistory`, implementada no `replay`. O processamento continua sem depender do replay.
- **Teste de propriedade:** pular para T dá o mesmo estado (pilotos, status da pista e feed) que tocar até T (`SeekIntegrationTest`).

**Medição (Interlagos 2025, máquina local, tempo do comando REST até o estado novo em `/state`):**

| Destino | Eventos reprocessados | Tempo total |
|---|---|---|
| Volta 1 | 53 | 83 ms |
| Volta 10 | 3.614 | 113 ms |
| Volta 30 | 11.241 | 147 ms |
| Volta 50 | 18.691 | 618 ms a frio · 275 ms a quente |
| Volta 71 (fim) | 26.198 | 441 ms |

No GP do México 2025 (outra corrida, 71 voltas): volta 50 em 490 ms a frio e 356 ms a quente, volta 71 em 559 ms. Duas abas com corridas diferentes (Interlagos e México) rodam ao mesmo tempo, cada uma com seu relógio, e o pulo numa não afeta a outra.

Com isso, **snapshots a cada N voltas não foram necessários**: o pior caso de uma corrida inteira fica abaixo de meio segundo com a JVM aquecida. Eles voltam a fazer sentido com `car_data` no histórico ou com corridas bem mais longas (seção 15).

**Virtual threads (Java 25):** cada sala de replay pode rodar numa *virtual thread*, o que torna barato ter muitas salas simultâneas. Até o Java 23, uma virtual thread dentro de um bloco `synchronized` ficava presa à thread de plataforma (*pinning*); o Java 24 corrigiu isso, mais um motivo para usar a LTS atual.
 

### 4.3 Processadores (`processing`)

**Responsabilidade:** consumir eventos brutos, manter o **estado atual da corrida** e calcular as **métricas derivadas**.

Rodam como **consumer group** no stream de eventos. Cada evento é processado e depois confirmado com `XACK`. Se o processador cair no meio, o evento fica na lista de pendentes e é reprocessado. Por isso **o processamento precisa ser idempotente**.

**Um consumidor por sala, nunca mais de um.** Num consumer group, as mensagens são *divididas* entre os consumidores. Se dois consumidores lerem o stream da mesma sala, eventos do mesmo piloto podem ser aplicados fora de ordem e corromper o estado. O estado da corrida depende da ordem, então o paralelismo é **entre salas**, nunca dentro de uma sala. Cada sala é atribuída a um único consumidor.

**Como a idempotência é garantida, na prática:**

- o hash da sala guarda `lastEventId`, o ID do último evento aplicado;
- um evento com ID menor ou igual a `lastEventId` é ignorado;
- a atualização do estado e do `lastEventId` acontece de forma **atômica**, num script Lua (ou `MULTI`/`EXEC`), e só depois vem o `XACK`.

Exemplo do problema que isso evita: incrementar `pit_stops` duas vezes para o mesmo pit stop.

**Honestidade sobre a v1:** no monólito, se o processo cai, o motor de replay cai junto e a sala morre. A recuperação pela lista de pendentes passa a importar de verdade quando os processadores virarem um serviço separado (seção 15). Apresente assim na entrevista.

**Estado mantido (Redis, hash por sala):**

- posição, gap para o líder e intervalo de cada piloto;
- pneu atual e idade em voltas;
- volta atual, melhor volta, último tempo de volta;
- número de pit stops;
- status da corrida (bandeira verde, amarela, SC, VSC, vermelha).

**Métricas calculadas por nós** (o diferencial do projeto, já que a API não entrega pronto):

| Métrica | Como calcular | Observação |
|---|---|---|
| **Ritmo recente** | Média dos tempos das últimas 5 voltas válidas | Excluir voltas de entrada e saída de box e voltas sob SC/VSC |
| **Delta de ritmo** | Ritmo recente do piloto menos o ritmo do carro da frente | Positivo = mais lento, negativo = está alcançando |
| **Degradação do pneu** | Regressão linear do tempo de volta **corrigido pelo combustível** pela idade do pneu, dentro do stint | A inclinação da reta = segundos perdidos por volta. Estimador de Theil–Sen (mediana das inclinações entre pares de voltas), implementado à mão: uma volta lenta por tráfego não arrasta a reta, como faria com mínimos quadrados. Sem a correção, a regressão **subestima** a degradação: o carro fica mais leve e ganha algo como 0,03 a 0,06 s por volta. Somar `voltas_de_corrida × fator` ao tempo de cada volta já resolve e é ótimo de explicar |
| **Voltas para alcançar** | `intervalo / delta de ritmo` (quando o delta é negativo) | "Em ~4 voltas ele está a menos de 1 s". O limiar de ataque depende da temporada: até 2025 era a zona de DRS; em 2026 o DRS deixou de existir |
| **Janela de pit provável** | Quando a perda acumulada por degradação supera o tempo médio de pit stop daquela pista | Modelo simples e explicável, não precisa ser perfeito |
| **Ameaça de undercut** | Carro de trás a menos de X segundos, com o pneu atual mais velho que N voltas e com degradação maior que a do carro da frente | Regra simples, mostrada como alerta. A OpenF1 não informa quais jogos de pneu cada piloto ainda tem, então a regra usa só o que os dados mostram |

Tudo isso em **classes puras de domínio**, sem dependência de Spring ou Redis. Isso facilita muito os testes (seção 8).

Depois de atualizar o estado, o processador publica uma **atualização compacta** no stream `pitwall:updates:{salaId}`.

**Como foi implementado:**

- **Ciclo de vida:** ao abrir uma sala, o replay publica um evento da aplicação (`RoomOpened`); o processamento ouve e inicia um consumidor numa virtual thread. Ao fechar (`RoomClosed`), o consumidor para **antes** de as chaves serem apagadas. Se os módulos virarem serviços separados, esse aviso passa a ser um stream de controle.
- **Lote atômico:** o consumidor lê até 500 eventos, aplica todos ao estado em memória e grava numa única transação **MULTI/EXEC**: campos do hash de estado + XADD das atualizações + XACK dos eventos. Ou tudo acontece, ou nada.
- **Recuperação:** ao iniciar, o consumidor continua a numeração (`seq`, `lastEventId`) gravada no hash e reprocessa primeiro as mensagens pendentes. Depois de uma falha no meio do loop, também relê as pendentes, porque um `XREADGROUP` com `>` nunca as entregaria de novo.
- **Leitura sem BLOCK:** o consumidor faz polling a cada 50 ms quando não há nada novo. Um `XREADGROUP ... BLOCK` prenderia a conexão compartilhada do Redis usada pelo resto da aplicação.
- **Hash de estado** `pitwall:state:{salaId}`: campo `meta` (época, seq, último evento, tempo virtual, status da pista, clima) e um campo `driver:{n}` por piloto, em JSON. Só os pilotos que mudaram são regravados.
- **Voltas representativas** (base do ritmo e da degradação): ficam fora a volta 1 (largada parada), as voltas de saída e de entrada dos boxes e as voltas que encostam num período de SC, VSC ou bandeira vermelha. Nos dados da OpenF1, o pit stop chega cerca de 20 s **depois** de terminar a volta de entrada, por isso a exclusão é avaliada a cada recálculo, e não quando a volta termina.
- **Neutralização:** começa em `SAFETY CAR DEPLOYED`, `VIRTUAL SAFETY CAR DEPLOYED` ou bandeira vermelha, e termina em `SAFETY CAR IN THIS LAP`, `VIRTUAL SAFETY CAR ENDING` ou na bandeira verde de relargada.
- **Ritmo** exige ao menos 3 voltas representativas; **degradação**, ao menos 4 no stint atual.

**Insights (como foi implementado e calibrado):**

- **Janela de pit:** perda acumulada `d · a(a+1)/2` (d = degradação, a = idade do pneu) comparada com o custo de uma parada. O custo é a mediana dos tempos de pit lane da própria corrida entre 10 e 30 s (paradas lentas de 30–40 s ficam de fora); sem paradas ainda, 22 s. Campo `pitWindow`: voltas até abrir, 0 = aberta, nulo sem degradação positiva.
- **Ameaça de undercut**, calibrada contra Interlagos 2025 com `RealRaceEvaluation` (teste opcional que roda a corrida inteira do banco local pelo `RaceState`): carro de trás a até 3 s na mesma volta, pneu com 10+ voltas, **janela de pit dele aberta**, degradação ≥ 0,03 s/volta e 0,03 maior que a do carro da frente, e **faltando 10+ voltas** (a distância vem de `max(lap_number)` quando a sala abre). A regra literal do plano gerava 60 alertas, com degradações negativas depois do VSC e alertas na volta 70; a calibrada gera 14, concentrados nas voltas 15–35. Só é avaliada em bandeira verde, e cada par (atacante, alvo, stint) alerta uma vez.
- **Precisão, sem enfeite:** dos 14 alertas, em 3 o carro de trás parou primeiro em até 5 voltas, e em 2 saiu à frente: SAI sobre ALB (alerta na volta 16, SAI parou na 17 e ALB na 35) e ALO sobre HUL (alerta na volta 23, ALO parou na 28 e HUL na 36). A regra aponta *oportunidade* pelos números; a equipe decide também por tráfego, estratégia de uma parada e pneus disponíveis, que a OpenF1 não informa.
- **Abandono:** carro que fica 3+ voltas atrás do líder em voltas completadas, descontando as voltas de atraso (`lapsDown`). Voltas anteriores à entrada da sala não contam contra ninguém. Em Interlagos 2025 detecta exatamente BOR, LEC e HAM, sem falso positivo. Campo `retired`; insight `RETIREMENT` uma vez por piloto.
- **Feed:** as mensagens da direção de prova e os insights ficam numa fila das últimas 40, salva no `meta` e enviada no `SNAPSHOT` (`feed`), para quem entra no meio da corrida ver o que já aconteceu.
 

### 4.4 Gateway em tempo real (`realtime`)

**Responsabilidade:** levar as atualizações até os navegadores.

- Consome `pitwall:updates:{salaId}` e envia via WebSocket para todos os clientes conectados naquela sala.
- Ao conectar, o cliente recebe primeiro um **snapshot completo** do estado (lido do Redis) e depois só os **deltas**. Sem isso, quem entra no meio do replay vê a tela vazia até tudo atualizar.
- **Número de sequência (`seq`):** existe uma condição de corrida entre ler o snapshot e começar a receber deltas, e o cliente pode perder um delta ou aplicar o mesmo duas vezes. Por isso o estado da sala tem um `seq` que sobe a cada atualização, o snapshot informa o `seq` em que foi tirado e cada delta leva o seu. O cliente descarta todo delta com `seq` menor ou igual ao do snapshot e, se perceber um buraco na sequência, pede um novo snapshot.
- Recebe os comandos do cliente (play, pause, velocidade, seek) e repassa ao Motor de Replay.

**Como foi implementado:**

- **Uma leitura por sala:** um `RoomChannel` por sala com clientes lê `pitwall:updates:{salaId}` com `XREAD` simples (sem consumer group, porque toda instância precisa de todas as atualizações e nada precisa de ACK) e repassa a todos os navegadores. Ele nasce na primeira conexão e para quando a última sai.
- **Snapshot sem buraco e sem duplicata:** o cliente é registrado em modo "aguardando snapshot" **antes** de o snapshot ser lido. Tudo o que chega nesse meio-tempo fica guardado; ao enviar o snapshot (tirado no `seq` S), só saem os deltas guardados com `seq > S`. Mensagens de controle (`REPLAY_STATUS`, `ERROR`) também esperam: a primeira mensagem de toda conexão é sempre o `SNAPSHOT`.
- **Status do replay:** enviado logo após cada comando e a cada 1 s (cobre o tempo virtual e comandos vindos do REST).
- **Cliente lento:** `ConcurrentWebSocketSessionDecorator` com limite de 5 s por envio e 1 MB de buffer; acima disso a conexão cai, e o navegador reconecta recebendo um snapshot novo.
- **Códigos de fechamento:** `4404` (sala não existe) e `4410` (sala encerrada); nos dois o navegador não tenta reconectar.
- **Origem:** só as origens de `PITWALL_ALLOWED_ORIGINS` abrem o WebSocket.
- **Estado de partida:** ao iniciar, a sala publica o último valor de posição, intervalo e clima até aquele instante. O grid de largada é registrado na OpenF1 cerca de uma hora antes da corrida, fora da janela do replay; sem isso a classificação ficaria vazia até a primeira ultrapassagem. O SEEK (Fase 7) usa o mesmo mecanismo.
- **Throttling de `POSITIONS`:** feito no processador, não no gateway. Agrupar no gateway quebraria a sequência de `seq` (o cliente veria buracos). O processador envia no máximo um `POSITIONS` a cada 250 ms de tempo real (`pitwall.processing.positions-interval`); as amostras do período ficam em memória até lá. Se o processo cair, perdem-se no máximo 250 ms de posições, que não fazem parte do snapshot.

**Throttling para posições do mapa:** o `location` chega a cerca de 3,7 Hz por carro. O gateway agrupa as posições de todos os carros em **uma mensagem a cada 250 ms** de tempo real, em vez de dezenas de mensagens por segundo. O frontend **interpola** entre os pontos para o movimento ficar suave (seção 6.3).

**Cuidado em velocidades altas:** a 10x, 250 ms de tempo real são 2,5 s de corrida, ou 150 a 200 m de pista. Se o lote levar só a última posição de cada carro, a interpolação em linha reta atravessa as curvas por dentro. Por isso o lote leva **todas as amostras do intervalo, cada uma com seu tempo virtual**, e o frontend interpola ao longo delas.
 

### 4.5 API REST (`api`)

Para tudo que não é tempo real.

| Método | Rota | Descrição |
|---|---|---|
| `GET` | `/api/meetings?year=2025` | Lista os GPs |
| `GET` | `/api/sessions` | Sessões no banco, mais recentes primeiro, com `imported` e `totalLaps` (implementada; o filtro por GP vem depois) |
| `GET` | `/api/sessions?meetingKey=...` | Sessões de um GP, indicando quais já foram importadas |
| `GET` | `/api/sessions/{sessionKey}/drivers` | Pilotos da sessão |
| `GET` | `/api/sessions/{sessionKey}/track` | Contorno da pista (para desenhar o mapa) |
| `GET` | `/api/sessions/{sessionKey}/laps?driver=44&until=...` | Voltas de um piloto com stint e composto (gráfico do painel em foco). `until` = tempo virtual da sala: o corte é no servidor, para não entregar o resto da corrida antes da hora |
| `POST` | `/api/rooms` | Cria uma sala de replay pausada `{sessionKey, speed}` e retorna o status com o `id` |
| `GET` | `/api/rooms` | Lista as salas abertas |
| `GET` | `/api/rooms/{roomId}` | Status do replay: tocando, velocidade, tempo virtual, época |
| `POST` | `/api/rooms/{roomId}/commands` | Mesmo formato dos comandos do WebSocket (`{"cmd": "SPEED", "value": 5}`); útil para depuração e como fallback |
| `DELETE` | `/api/rooms/{roomId}` | Encerra a sala e apaga o stream |
| `GET` | `/api/rooms/{roomId}/state` | Snapshot da corrida (fallback sem WebSocket); depende do estado da seção 4.3 |
| `POST` | `/api/admin/imports` | Dispara a importação de uma sessão |
| `GET` | `/api/admin/imports/{id}` | Progresso da importação |

Documentação automática com **springdoc-openapi** (Swagger UI em `/swagger-ui.html`).

---

## 5. Contratos de mensagens

Formatos estáveis e versionados. Todo evento leva `v` (versão do esquema), o que permite evoluir sem quebrar consumidores.
 

### Evento bruto (stream `pitwall:events:{roomId}`)

```json
{
  "v": 1,
  "epoch": 0,
  "type": "LAP_COMPLETED",
  "sessionKey": 9662,
  "driverNumber": 5,
  "ts": "2025-11-09T17:42:13.512Z",
  "payload": {
    "lapNumber": 38,
    "lapDuration": 72.418,
    "sector1": 18.201, "sector2": 35.774, "sector3": 18.443,
    "isPitOutLap": false
  }
}
```

Tipos: `POSITION`, `INTERVAL`, `LOCATION`, `LAP_COMPLETED`, `STINT_STARTED`, `PIT_STOP`, `RACE_CONTROL`, `WEATHER`, `CAR_DATA`.
 

### Mensagens para o cliente (WebSocket)

```json
{ "v": 1, "epoch": 2, "seq": 1840, "kind": "SNAPSHOT", "virtualTime": "...", "race": { ... }, "drivers": [ ... ] }
{ "v": 1, "epoch": 2, "seq": 1841, "kind": "DRIVER_UPDATE", "driverNumber": 5, "changes": { "position": 3, "gapToLeader": 8.412, "tyreAge": 14 } }
{ "v": 1, "epoch": 2, "seq": 1842, "kind": "POSITIONS", "samples": [ { "t": "...", "cars": [ { "n": 5, "x": 1203, "y": -455 }, ... ] }, ... ] }
{ "v": 1, "epoch": 2, "seq": 1843, "kind": "RACE_CONTROL", "flag": "YELLOW", "message": "..." }
{ "v": 1, "epoch": 2, "seq": 1844, "kind": "INSIGHT", "type": "UNDERCUT_THREAT", "driverNumber": 16, "target": 5, "text": "..." }
{ "v": 1, "epoch": 2, "seq": 1845, "kind": "REPLAY_STATUS", "playing": true, "speed": 5, "virtualTime": "..." }
```

- `epoch`: incrementado a cada SEEK. Mensagens de época anterior são descartadas (seção 4.2).
- `seq`: crescente dentro da sala. O cliente descarta deltas com `seq` menor ou igual ao do snapshot (seção 4.4).
- `POSITIONS` leva todas as amostras do intervalo, cada uma com seu tempo virtual `t` (seção 4.4).
- Também existem `TRACK_STATUS` (`GREEN`, `SAFETY_CAR`, `SAFETY_CAR_ENDING`, `VIRTUAL_SAFETY_CAR`, `VIRTUAL_SAFETY_CAR_ENDING`, `RED_FLAG`, `CHEQUERED`) e `WEATHER`.
- Campos de `DRIVER_UPDATE.changes`: `position`, `gapToLeader`, `interval`, `lapsDown`, `lap` (volta em andamento), `lastLap`, `bestLap`, `compound`, `tyreAge`, `stint`, `pitStops`, `pace`, `paceDelta`, `degradation`, `lapsToCatch`, `pitWindow`, `retired`.
- `INSIGHT.type`: `UNDERCUT_THREAT` (com `interval`, `tyreAge`, `degradation`, `targetDegradation`, `lap`), `PIT_WINDOW_OPEN` (`tyreAge`, `degradation`, `pitLoss`, `lap`) e `RETIREMENT` (`lapsCompleted`). O `text` é um resumo em português com números de carro; o frontend monta o texto com as siglas.
- `SNAPSHOT.feed`: últimas 40 mensagens `RACE_CONTROL` e `INSIGHT`, da mais antiga para a mais recente.

### Comandos do cliente

```json
{ "cmd": "PLAY" }
{ "cmd": "PAUSE" }
{ "cmd": "SPEED", "value": 5 }
{ "cmd": "SEEK", "lap": 40 }
{ "cmd": "FOCUS", "driverNumber": 5 }
{ "cmd": "RESYNC" }
```

`SEEK` aceita `lap` (início da volta do líder) ou `at` (instante ISO-8601). Depois de um SEEK, o próprio servidor publica um `SNAPSHOT` da época nova; o cliente ignora os deltas desde o status com a época nova até esse snapshot, e só pede `RESYNC` se ele não chegar até o próximo status.

`RESYNC` pede um snapshot novo (o cliente detectou um buraco no `seq`). Comando inválido ou JSON malformado não derruba a conexão: o servidor responde `{ "v": 1, "kind": "ERROR", "message": "..." }`.

Nota: `DRIVER_UPDATE` envia **só os campos que mudaram** (delta). Isso reduz bastante o tráfego e é um bom ponto para explicar no README.

---

## 6. Frontend (Next.js)

### 6.1 Telas

**1. Início / seleção**

- Lista de temporadas e GPs; ao escolher um, aparecem as sessões disponíveis.
- Sessões já importadas ficam com o botão "Assistir replay". As outras mostram "Importar" (só para admin, ou pré-importe algumas corridas marcantes antes do deploy).

**2. Pit Wall (tela principal)**, layout de 3 colunas no desktop:

```
┌──────────────────────┬──────────────────────────┬─────────────────┐
│  CLASSIFICAÇÃO       │       MAPA DA PISTA      │  DIREÇÃO DE     │
│  pos · piloto · gap  │   (carros se movendo)    │  PROVA (feed)   │
│  int · pneu · idade  │                          │                 │
│  último · melhor     ├──────────────────────────┤  INSIGHTS       │
│                      │  PILOTO EM FOCO          │  (undercut,     │
│                      │  ritmo · degradação ·    │   alcance, pit) │
│                      │  gráfico de voltas       │                 │
├──────────────────────┴──────────────────────────┤  CLIMA          │
│  ▶ ❚❚  1x 2x 5x 10x   ──●──────── volta 38/71   │                 │
└─────────────────────────────────────────────────┴─────────────────┘
```

- No celular: abas (Classificação · Mapa · Feed).

**3. Engenharia (**`/engenharia`**)**, uma página bônus que chama muita atenção em portfólio:

- eventos processados por segundo, lag dos consumidores, conexões WebSocket ativas e salas abertas;
- ao vivo, lendo as métricas do próprio backend (seção 9).
- Mostra que você se importa com o sistema rodando, não só com a tela bonita.

### 6.2 Estado no frontend

- Um único store (Zustand) com o estado da corrida.
- O hook `useRaceSocket(roomId)` conecta, aplica o `SNAPSHOT` e depois aplica cada delta no store.
- Descarta mensagens de `epoch` antiga e deltas com `seq` menor ou igual ao último aplicado. Se detectar um buraco no `seq`, pede um novo snapshot.
- Reconexão automática com backoff. Ao reconectar, pede um novo snapshot.

### 6.3 O mapa animado (o "momento uau")

1. **Contorno da pista:** pegar os pontos de `location` de uma volta limpa de um piloto qualquer e desenhar um `<path>` SVG.
2. **Normalização:** as coordenadas da OpenF1 vêm numa escala própria, então é preciso calcular min/max de x e y e mapear para o `viewBox` do SVG, mantendo a proporção.
3. **Carros:** um círculo por piloto, na cor da equipe (vem em `/drivers`), com o número.
4. **Interpolação:** as posições chegam a cada 250 ms, com todas as amostras do intervalo. Com `requestAnimationFrame`, o frontend reproduz as amostras no tempo virtual e interpola linearmente **entre amostras consecutivas**, não entre o primeiro e o último ponto do lote. Sem isso, os carros "teleportam" em 1x e cortam curvas em 5x e 10x. Evolução opcional: projetar cada posição sobre o contorno da pista.
5. Clicar num carro = `FOCUS` naquele piloto.

**Como foi implementado:**

- **Contorno:** `GET /api/sessions/{key}/track` devolve os pontos da **volta mais rápida** da corrida (fora a volta 1 e as de saída dos boxes). A mais rápida nunca é sob safety car nem tem pit stop, então o traçado é o da pista. Pontos em (0, 0) são falhas de leitura e ficam de fora. Em Interlagos 2025: volta 59 do Albon, 276 pontos, consulta de 15 ms.
- **Normalização:** o `viewBox` usa as coordenadas da própria OpenF1 com margem de 6%, e o y é invertido (na OpenF1 ele cresce para cima). A proporção é mantida sem converter escala.
- **Fora do React:** as amostras vão do WebSocket direto para um `PositionBuffer` (por carro, em ordem de tempo), e um laço de `requestAnimationFrame` move cada carro com `setAttribute("transform")`. Sessenta quadros por segundo não viram sessenta renders.
- **Relógio de reprodução:** desenha um pouco atrás da amostra mais recente (600 ms reais, ou seja, 6 s de corrida a 10x), para sempre ter duas amostras entre as quais interpolar. Anda na velocidade do replay, corrige a deriva aos poucos, nunca passa da última amostra e pula direto quando a diferença é grande (reconexão, SEEK).
- **Medição real (Interlagos, no navegador):**
  - em 1x, todo carro em movimento fica a no máximo 1,1 m do traçado e anda no máximo cerca de 1 m por quadro, sem travadas;
  - em 10x, 95% das posições ficam a menos de 1 m do traçado (máximo 3 m; o carro no pit lane sai do traçado, como deveria);
  - ritmo de mais de 120 quadros por segundo.
- **Foco:** clicar num carro ou numa linha da tabela destaca o piloto nos dois lugares. O foco fica só no navegador: a telemetria do piloto é buscada por REST (seção 6.5), sem comando `FOCUS` no servidor.

**Biblioteca de gráficos:** Recharts ou visx para o gráfico de tempos de volta. O mapa fica em SVG puro, sem biblioteca, porque é simples e mostra domínio.
 

### 6.4 Identidade visual

- Tema escuro, inspirado em telas de engenharia: fundo quase preto, tipografia monoespaçada para números (ex.: JetBrains Mono) e uma cor de destaque.
- Cores dos pneus no padrão visual de corrida: macio vermelho, médio amarelo, duro branco, intermediário verde, chuva azul.
- **Sem logos oficiais** de categoria ou equipes. As cores das equipes vêm da API como dado e podem ser usadas.

### 6.5 Telemetria e análise do piloto (como foi implementado)

A sala virou uma tela de engenharia: classificação, mapa e feed no topo; abaixo, a análise do piloto e a estratégia de pneus de todo o grid. Tudo em português, inclusive as mensagens da direção de prova.

- **Endpoints novos (só leitura, cortados pelo tempo virtual da sala com `?until=`):**
  - `GET /api/sessions/{key}/telemetry?driver=&lap=&until=`: canais do carro (`car_data`), posições e parciais de uma volta. Uma volta que ainda não terminou no relógio da sala responde 404.
  - `GET /api/sessions/{key}/strategy?until=`: stints de todos os pilotos, cada um cortado na última volta completada. A troca de pneu só aparece depois de acontecer.
- **Telemetria sob demanda, por REST, e não pelo WebSocket:** uma volta completa não muda, então é buscada uma vez e fica em cache no navegador. O comando `FOCUS` no servidor deixou de ser necessário.
- **Cálculos no frontend (`lib/telemetry.ts`, com testes):**
  - distância integrada da velocidade (a OpenF1 não manda distância), com pontos sintéticos no início e no fim para o tempo final bater com o oficial;
  - delta entre duas voltas alinhado pela fração percorrida (a distância integrada varia alguns metros entre voltas);
  - 24 minissetores pintados na pista com a cor de quem foi mais rápido;
  - leituras da volta: velocidade máxima e mínima, parcela do tempo com acelerador a fundo, freando e com DRS aberto, trocas de marcha e "tirada de pé antes da frenagem" (estimativa).
- **Padrões da análise:** sem escolha, mostra o líder; compara com o carro da frente (ou o 2º colocado) na mesma volta; acompanha a última volta completada até o usuário escolher outra.
- **Limites, ditos na tela:** cerca de 4 amostras por segundo e freio só ligado ou desligado. Temperaturas, pressões, combustível e bateria são dados privados das equipes e não aparecem; nada disso é inventado.
- **Ferramentas de estratégia do muro de boxes:**
  - **"Se parar nesta volta":** gap atual + perda estimada da parada, comparado com o gap dos outros carros na volta do líder (`lib/strategy.ts`, com testes). Aparece como coluna na classificação e como frase na análise do piloto. Projeção de bandeira verde; com a pista neutralizada, a tela avisa que a parada custa menos.
  - **Perda no pit** (`GET /api/sessions/{key}/pit-loss`, regra em `domain.PitLoss`): para cada parada, volta de entrada + volta de saída − 2 × a mediana das voltas limpas do piloto por perto; o resultado é a mediana entre as paradas. Ficam fora reparos (mais de 6 s parado) e resultados implausíveis. Deu 21,3 s em Interlagos e 21,4 s no México.
  - **Evolução dos gaps** (`GET /api/sessions/{key}/gaps`): distância para o líder ao fim de cada volta, calculada só da tabela de voltas (a volta N termina quando a N+1 começa). Paradas marcadas com círculo vazado, segundo piloto de cada equipe em linha tracejada, sigla na ponta.
  - **Setores coloridos** (`GET /api/sessions/{key}/sectors`): os três setores da última volta de cada piloto, em roxo (melhor da corrida), verde (melhor pessoal) ou amarelo.
- **Direção de prova em português (`lib/race-control.ts`, com testes):** padrões levantados das mensagens reais das corridas importadas; o que não casar aparece no original.

---

## 7. Modelo de dados (TimescaleDB)

### Tabelas de referência (PostgreSQL normal)

```sql
CREATE TABLE sessions (
  session_key   INT PRIMARY KEY,
  meeting_key   INT NOT NULL,
  year          INT NOT NULL,
  circuit       TEXT NOT NULL,
  session_type  TEXT NOT NULL,       -- Race, Qualifying, Sprint...
  date_start    TIMESTAMPTZ NOT NULL,
  date_end      TIMESTAMPTZ NOT NULL,
  imported_at   TIMESTAMPTZ
);
 
CREATE TABLE drivers (
  session_key    INT REFERENCES sessions,
  driver_number  INT,
  name_acronym   TEXT,
  full_name      TEXT,
  team_name      TEXT,
  team_colour    TEXT,
  PRIMARY KEY (session_key, driver_number)
);
 
CREATE TABLE import_jobs (
  id            UUID PRIMARY KEY,
  session_key   INT REFERENCES sessions,
  status        TEXT NOT NULL,        -- PENDING, RUNNING, DONE, FAILED
  endpoint      TEXT,                 -- etapa atual
  cursor_ts     TIMESTAMPTZ,          -- onde parou (para retomar)
  error         TEXT,
  updated_at    TIMESTAMPTZ NOT NULL
);
```

### Séries temporais (hypertables)

```sql
CREATE TABLE car_location (
  ts             TIMESTAMPTZ NOT NULL,
  session_key    INT NOT NULL,
  driver_number  INT NOT NULL,
  x INT, y INT, z INT,
  UNIQUE (session_key, driver_number, ts)   -- garante idempotência no import
);
SELECT create_hypertable('car_location', 'ts');
 
-- Mesmo padrão para: intervals, positions, car_data, weather, race_control
```

### Dados por volta (tabelas normais)

```sql
CREATE TABLE laps (
  session_key    INT, driver_number INT, lap_number INT,
  date_start     TIMESTAMPTZ,
  lap_duration   NUMERIC(8,3),
  sector1 NUMERIC(7,3), sector2 NUMERIC(7,3), sector3 NUMERIC(7,3),
  is_pit_out_lap BOOLEAN,
  PRIMARY KEY (session_key, driver_number, lap_number)
);
 
CREATE TABLE stints (
  session_key INT, driver_number INT, stint_number INT,
  compound TEXT, lap_start INT, lap_end INT, tyre_age_at_start INT,
  PRIMARY KEY (session_key, driver_number, stint_number)
);
```

**Migrações com Flyway**: cada mudança de esquema é um arquivo versionado (`V1__init.sql`, `V2__...`). Nunca altere o banco à mão.

---

## 8. Testes

| Tipo | O quê | Ferramentas |
|---|---|---|
| **Unitário** | Cálculos de domínio: ritmo, regressão de degradação, voltas para alcançar, janela de pit, relógio virtual | JUnit 5, AssertJ |
| **Integração** | Import em banco real, consumo e ACK no Redis Streams, consultas Timescale | **Testcontainers** (sobe Postgres/Timescale e Redis reais em Docker durante o teste) |
| **Contrato HTTP** | Cliente da OpenF1 com respostas simuladas, incluindo 429 e 500 | WireMock |
| **Determinismo do replay** | Rodar o mesmo trecho duas vezes a 10x e verificar que o estado final é idêntico | JUnit + fixture de uma sessão pequena |
| **Frontend** | Aplicação de deltas no store e interpolação | Vitest |

**Fixture de teste:** salve em `src/test/resources` um recorte pequeno e real de uma corrida (algumas voltas, poucos pilotos). Testes não devem chamar a OpenF1 de verdade.

**Relógio nos testes:** todo código que depende do tempo recebe um `java.time.Clock`. Os testes usam um relógio controlado e avançam os ticks manualmente, o que deixa o teste de determinismo estável.

**CI (GitHub Actions):** a cada push, rodar build, testes do backend (com Testcontainers) e lint e testes do frontend. O badge verde vai no README.

---

## 9. Observabilidade

- **Spring Boot Actuator + Micrometer**, com métricas expostas em `/actuator/prometheus`.
- Métricas customizadas:
  - `pitwall.events.published` (contador, por tipo de evento)
  - `pitwall.events.processed` e `pitwall.processing.duration` (timer)
  - `pitwall.consumer.lag` (quantos eventos o processador está atrasado)
  - `pitwall.ws.connections` (gauge)
  - `pitwall.rooms.active` (gauge)
- **Logs estruturados em JSON**, com `roomId` e `sessionKey` em todas as linhas (MDC). Assim dá para filtrar tudo de uma sala.
- A página `/engenharia` do frontend consome um endpoint resumido dessas métricas.
- Opcional: Prometheus + Grafana no docker-compose de desenvolvimento.

**Como foi implementado:**

- **Métricas** (nomes em `shared.PitwallMetrics`):
  - `pitwall.events.published` com a tag `type`, contada depois do pipeline de XADD;
  - `pitwall.events.processed`, e `pitwall.processing.duration` (timer por lote: aplicar + MULTI/EXEC, com p50/p95);
  - `pitwall.ws.connections` e `pitwall.rooms.active` são gauges lidos na hora do scrape.
- **Atraso do consumidor:** para cada sala, `lag` + pendentes do `XINFO GROUPS`. O `lag` (Redis 7+) conta as entradas ainda não entregues ao grupo; os pendentes, as entregues sem ACK. É calculado só quando alguém lê a métrica, nunca no caminho do processamento.
- **`GET /api/engineering`:** resumo lido do próprio `MeterRegistry`, com contadores acumulados, atraso, conexões, salas, p95, heap e uptime. A página calcula as taxas pela diferença entre leituras de 1 s. O servidor não guarda estado por visitante, e um contador que diminui (backend reiniciou) vira taxa 0, não negativa.
- **Logs:** no perfil `prod`, saem estruturados em JSON (formato ECS nativo do Spring Boot), um objeto por linha, com o MDC (`roomId`, `sessionKey`, `importJobId`) em cada linha. Localmente continuam em texto. As threads do replay, do processador e do gateway colocam o `roomId` no MDC.
- **Taxas:** o número em destaque é a média dos últimos 5 s. A taxa de 1 s oscila (~700 a ~850 eventos/s a 10x) porque o replay publica em ticks de 100 ms e o processador consome em lotes de até 500, e cada janela de 1 s corta esses ciclos num ponto diferente. Os totais batem: publicados = processados + atraso.
- **Página `/engenharia`:** seis cartões com o valor atual e um minigráfico do último minuto (eventos publicados/s, processados/s, atraso, conexões, salas, p95 do lote), mais os eventos por tipo e um resumo do sistema.
- **Nos testes:** o Spring Boot desliga a exportação de métricas por padrão; o teste do `/actuator/prometheus` usa `@AutoConfigureMetrics`.

---

## 10. Estrutura do repositório

```
pitwall/
├── backend/
│   ├── src/main/java/dev/arthur/pitwall/
│   │   ├── ingestion/        # cliente OpenF1, importador, rate limiter
│   │   ├── replay/           # relógio virtual, salas, motor
│   │   ├── processing/       # consumidores, estado da corrida
│   │   ├── domain/           # cálculos puros (sem Spring)
│   │   ├── realtime/         # WebSocket, gateway
│   │   ├── api/              # controllers REST, DTOs
│   │   └── shared/           # config, contratos de eventos, utilidades
│   ├── src/main/resources/db/migration/   # Flyway
│   └── src/test/...
├── frontend/
│   ├── app/                  # rotas Next.js (App Router)
│   ├── components/           # Classificação, Mapa, Feed, Controles
│   ├── lib/                  # socket, store, interpolação
│   └── ...
├── docs/
│   ├── arquitetura.md
│   ├── decisoes/             # ADRs (registros de decisão)
│   └── img/                  # diagramas e GIFs do README
├── docker-compose.yml        # timescaledb + redis (+ app em produção)
├── .github/workflows/ci.yml
└── README.md
```

**ADRs (Architecture Decision Records):** um arquivo curto por decisão importante, como `0001-redis-streams-em-vez-de-kafka.md` ou `0002-monolito-modular.md`, contendo contexto, decisão, alternativas e consequências. Recrutadores técnicos adoram isso, e o conteúdo já está neste documento.

---

## 11. Stack

| Camada | Tecnologia | Por quê |
|---|---|---|
| Linguagem backend | **Java 25** | LTS atual. Virtual threads sem *pinning* em `synchronized`, records, pattern matching |
| Framework | **Spring Boot 4** | Padrão de mercado em Java. A linha 3.x está saindo do suporte gratuito |
| Acesso a dados | Spring JDBC (`JdbcClient`) para séries temporais; Spring Data JPA opcional para cadastros | JPA não é bom para inserir milhões de linhas; JDBC com batch é |
| Streams / estado | **Redis 8** (Streams + Hashes) | Ver seção 3.3 |
| Banco | **TimescaleDB 2.32** (Postgres 18) | Ver seção 3.4 |
| Migrações | Flyway | Esquema versionado |
| HTTP client | `RestClient` (Spring 6.1+) | API síncrona moderna, combina com virtual threads |
| Rate limit | Implementação própria | Janela deslizante (ver seção 4.1) |
| Tempo real | Spring WebSocket (puro ou STOMP, a decidir) | Ver seção 3.5 |
| Testes | JUnit 5, AssertJ, Testcontainers, WireMock | |
| Frontend | **Next.js + TypeScript + Tailwind** | Sua stack atual |
| Estado frontend | Zustand | Simples, sem boilerplate |
| Gráficos | Recharts | |
| Infra | Docker Compose | |
| CI | GitHub Actions | |

---

## 12. Plano de execução em fases

Cada fase termina com **algo funcionando + commit + uma linha no README**. Não avance de fase com a anterior quebrada.
 

### Fase 0 — Fundação (1–2 dias)

- Monorepo, Spring Boot inicializado, Next.js inicializado.
- `docker-compose.yml` com TimescaleDB e Redis.
- Flyway com a migração inicial.
- CI básico rodando build.
- ✅ **Pronto quando:** `docker compose up` + backend sobe + `/actuator/health` responde `UP`.

### Fase 1 — Importador (3–5 dias)

- Cliente da OpenF1 com `RestClient`.
- Rate limiter (janela deslizante) + retry com backoff.
- Import de `sessions`, `drivers`, `laps`, `stints`, `pit`, `race_control`, `weather` e `position`.
- Import em janelas de tempo de `intervals`, `location` e `car_data`.
- Tabela `import_jobs` com retomada.
- Testes com WireMock (incluindo 429) e Testcontainers.
- ✅ **Pronto quando:** uma corrida inteira está no banco, rodar o import de novo não duplica nada e matar o processo no meio e reiniciar continua de onde parou.

### Fase 2 — Motor de Replay (3–4 dias)

- Relógio virtual + classe testada isoladamente.
- Leitura em lotes ordenada por timestamp.
- Publicação no Redis Stream.
- Comandos PLAY, PAUSE e SPEED.
- ✅ **Pronto quando:** com `redis-cli XREAD`, você vê os eventos da corrida saindo no ritmo certo a 1x e 10x.

### Fase 3 — Processamento + estado da corrida (4–6 dias)

- Consumer group, ACK e tratamento de pendentes.
- Estado da corrida no Redis: posições, gaps, pneus, voltas.
- Cálculos de domínio: ritmo recente, delta, degradação (regressão linear), voltas para alcançar.
- Testes unitários de todos os cálculos.
- ✅ **Pronto quando:** pausando o replay em qualquer volta, o estado no Redis bate com a classificação real daquele momento (confira com uma fonte pública da corrida).

### Fase 4 — Tempo real + painel (5–7 dias) ⭐

- Gateway WebSocket: snapshot inicial + deltas.
- Frontend: tela de seleção e tabela de classificação ao vivo.
- Controles de replay (play, pause, velocidade).
- ✅ **Pronto quando:** você abre o navegador, escolhe uma corrida e assiste à classificação mudando sozinha. **Primeiro "momento uau".**

### Fase 5 — Mapa animado (3–5 dias) ⭐

- Endpoint do contorno da pista, normalização e SVG.
- Posições agrupadas a cada 250 ms + interpolação no frontend.
- Clique no carro = foco no piloto.
- ✅ **Pronto quando:** todos os carros se movem suavemente pela pista, sem teleportes e sem cortar curvas, **em 1x e em 10x**. **Grave o GIF aqui.**

### Fase 6 — Insights e direção de prova (3–4 dias)

- Janela de pit, ameaça de undercut, feed da direção de prova, clima.
- Painel do piloto em foco com gráfico de tempos de volta por stint.
- ✅ **Pronto quando:** num replay, aparece um alerta de undercut que bate com o que aconteceu de verdade na corrida.

### Fase 7 — Salas e SEEK (3–5 dias)

- Várias salas simultâneas, cada uma com seu relógio (virtual threads).
- SEEK por reprocessamento; depois, evoluir para snapshots a cada N voltas.
- ✅ **Pronto quando:** duas abas assistem a corridas diferentes ao mesmo tempo e o pulo para a volta 50 mostra o estado correto em menos de 1 segundo.

### Fase 8 — Observabilidade (2–3 dias)

- Métricas customizadas, logs JSON e página `/engenharia`.
- ✅ **Pronto quando:** a página mostra eventos/s e conexões ativas mudando ao vivo.

### Fase 9 — Deploy + vitrine (3–4 dias)

- Backend + Timescale + Redis num VPS com Docker Compose. Frontend na Vercel ou no mesmo VPS atrás de um proxy (Caddy faz HTTPS automático).
- Pré-importar de 3 a 5 corridas marcantes, para o visitante ter o que assistir sem esperar import.
- README completo (seção 14), GIF, diagrama e link no marquescode.com.
- ✅ **Pronto quando:** qualquer pessoa abre a URL no celular e assiste a um replay.

**Estimativa total:** a soma das fases dá de 30 a 45 **dias de trabalho dedicado**. Em paralelo com trabalho e faculdade, o realista é de **3 a 4 meses**. As fases 4 e 5 são as que dão o resultado visual. Se precisar cortar, a 7 e a 8 podem ficar para depois do deploy.

---

## 13. Riscos e cuidados

| Risco | Mitigação |
|---|---|
| **Marca registrada** ("F1", "Formula 1", logos) | Nome do projeto sem essas marcas. Sem logos oficiais. Aviso no rodapé e no README: "projeto não oficial, sem afiliação com a Fórmula 1; dados via OpenF1". |
| **Rate limit da OpenF1** | Importador com limitador de janela deslizante, dados guardados no banco e nunca chamar a API a partir do replay |
| **Mudança na API / plano gratuito** | Camada de cliente isolada (adapter). Dados já importados continuam funcionando |
| **Dados com buracos** (piloto sem `location` por alguns segundos, volta sem tempo) | Tratar nulos explicitamente; o frontend mantém a última posição conhecida |
| **Memória no replay** | Leitura em lotes/cursor, nunca a corrida inteira em memória |
| **Escopo crescendo** | Seguir as fases. Ideias novas vão para a seção "Evoluções", não para a fase atual |
| **Custo do VPS** | Redis + Timescale + app cabem num VPS pequeno. Comprima as hypertables antigas |
| **Memória do Redis** | `XADD ... MAXLEN ~ N` em todos os streams; apagar streams e estado quando a sala fecha; TTL para salas ociosas |
| **Abuso da URL pública** | Limite de salas simultâneas (global e por IP), timeout de inatividade e autenticação nas rotas `/api/admin/*` |
| **Eventos fora de ordem ou duplicados** | Um consumidor por sala, `lastEventId` aplicado de forma atômica, `epoch` no SEEK e `seq` nos deltas (seções 4.2 a 4.4) |
| **Mudança de regulamento** | Regras que dependem da temporada (DRS até 2025, número de carros) vêm dos dados ou de configuração por ano, nunca fixas no código |

---

## 14. Roteiro do README (vitrine)

1. **Título + frase de efeito** + GIF do mapa animado logo no topo.
2. **Link do demo ao vivo.**
3. **O que é** (3 linhas).
4. **Arquitetura**: o diagrama Mermaid da seção 3.1.
5. **Decisões técnicas**: links para os ADRs (Redis vs Kafka, monólito modular, Timescale, WebSocket).
6. **Desafios interessantes**: relógio virtual, SEEK com snapshots, rate limiting, interpolação do mapa, regressão de degradação.
7. **Como rodar localmente**: `docker compose up` em três comandos no máximo.
8. **Testes e CI**: badge, cobertura e uso de Testcontainers.
9. **Próximos passos**.
10. **Aviso legal** de projeto não oficial.

O README é escrito **em português**, no mesmo padrão dos outros repositórios de portfólio (cabeçalho centralizado, sumário numerado, destaques, telas, limitações e histórico). Uma versão em inglês pode vir depois.

Este documento de projeto fica em `docs/plano.md`, e as decisões viram ADRs em `docs/decisoes/`. O `README.md` da raiz é só a vitrine.

---

## 15. Evoluções futuras (depois da v1)

- **Modo ao vivo** com a assinatura da OpenF1: implementar `LiveSource` usando a mesma interface do replay.
- **Kafka** no lugar do Redis Streams, para comparar e documentar a migração.
- **Separar em serviços** (importador, processamento, gateway) com deploy independente.
- **Simulador de estratégia**: Monte Carlo sobre o modelo de degradação ("e se ele tivesse parado na volta 20?").
- **Snapshots do estado a cada N voltas** para o SEEK: carregar o mais próximo antes do destino e reprocessar só a diferença (event sourcing). Hoje o reprocessamento completo fica abaixo de 0,5 s (seção 4.2); passa a valer a pena com `car_data` no histórico.
- **Testes de carga** com k6: quantas conexões WebSocket simultâneas o sistema aguenta? O resultado vai no README.

---

## 16. Glossário rápido

| Termo | Significado |
|---|---|
| **Gap** | Distância em segundos para o líder |
| **Intervalo** | Distância em segundos para o carro imediatamente à frente |
| **Stint** | Trecho da corrida com o mesmo jogo de pneus |
| **Undercut** | Parar antes do rival para ganhar tempo com pneu novo |
| **Overcut** | Parar depois do rival, aproveitando pista livre |
| **SC / VSC** | Safety car / safety car virtual |
| **DRS** | Asa móvel para ultrapassagem quando o carro está a menos de 1 s do da frente. Usada até 2025; deixou de existir no regulamento de 2026 |
| **Hypertable** | Tabela do TimescaleDB particionada automaticamente por tempo |
| **Consumer group** | Grupo de consumidores que dividem as mensagens de um stream, cada mensagem processada por um só. Por isso, no Pit Wall, cada sala tem um único consumidor: dividir as mensagens de uma sala quebraria a ordem |
| **ACK** | Confirmação de que a mensagem foi processada |
| **Idempotência** | Processar a mesma coisa duas vezes gera o mesmo resultado, sem duplicar |
| **Backpressure** | Mecanismo para quando chegam mais dados do que o sistema consegue processar |
| **Event sourcing** | Reconstruir o estado reaplicando a sequência de eventos |
| **Época (`epoch`)** | Contador da sala incrementado a cada SEEK; mensagens de época anterior são descartadas |
| **Número de sequência (`seq`)** | Contador crescente das atualizações de uma sala; permite descartar deltas repetidos e detectar perdidos |

---

*Projeto não oficial. Sem qualquer afiliação com a Fórmula 1, a FIA ou suas empresas. Dados de corrida fornecidos pela OpenF1 (openf1.org).*
 