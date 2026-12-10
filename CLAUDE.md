# Pit Wall: instruções para o agente

Painel de telemetria de corrida em tempo real, com replay de corridas passadas. Projeto de portfólio.
Documento de projeto (arquitetura, contratos, fases): `docs/plano.md`. Leia a seção relevante antes de implementar.

## Regras que valem sempre
- Responda em português brasileiro, de forma direta, técnica e didática.
- Antes de editar, apresente um plano curto: o que, onde (caminhos completos), por quê, riscos e como validar. Se Arthur já pediu a implementação e o escopo está claro, pode seguir, sem ampliar o escopo.
- **Nunca execute commit, push, merge, rebase, tag, reset --hard ou clean.** Prepare as alterações e entregue os comandos para Arthur executar. Isso também está bloqueado em `.claude/settings.json`.
- Nunca afirme que executou, testou ou validou algo que não fez.
- Operações de banco seguem a skill `database-safety-and-permissions`: leitura liberada; escrita só com autorização, exceto no banco local descartável do docker-compose durante a inicialização.

## Formato de retorno (único)
Ao fim de uma implementação: **O que foi feito · Onde (arquivos) · Como funciona · Como validar (executado vs. recomendado) · Pontos de atenção · O que aprender**. O tamanho de cada seção é proporcional à tarefa. As skills de Git e de mentoria complementam este formato (estado do Git, comandos sugeridos, conceitos), não criam outro.

## Ambiente local
Portas próprias, para não conflitar com outros projetos da máquina:

| Serviço | Porta no host |
|---|---|
| TimescaleDB | 5442 |
| Redis | 6389 |
| Backend | 8090 |
| Frontend | 3001 |

```bash
docker compose up -d                          # TimescaleDB + Redis
cd backend && PITWALL_ADMIN_TOKEN=<token> ./mvnw spring-boot:run   # http://localhost:8090/actuator/health
# importar uma sessão (ex.: 9869 = corrida de Interlagos 2025):
curl -X POST localhost:8090/api/admin/imports -H "Content-Type: application/json" -H "X-Admin-Token: <token>" -d '{"sessionKey":9869}'
cd backend && ./mvnw verify                   # testes (Testcontainers, precisa de Docker)
cd frontend && npm run dev                    # http://localhost:3001
cd frontend && npm run lint && npm test && npm run build
```

## Convenções
- Backend: Java 25, Spring Boot 4, Maven Wrapper, pacote `dev.arthur.pitwall`, módulos `ingestion`, `replay`, `processing`, `domain`, `realtime`, `api`, `shared`.
- `domain` não depende de Spring nem de Redis. Código que depende do tempo recebe um `java.time.Clock`.
- Esquema só por migração Flyway (`backend/src/main/resources/db/migration`). Nunca altere o banco à mão.
- As imagens Docker do `docker-compose.yml` e do `TestcontainersConfiguration.java` devem ser as mesmas.
- Commits no padrão Conventional Commits. **Não cite fases do plano na mensagem** (nada de "fase 1"); descreva a mudança em si.
- Frontend: Next.js 16 (App Router). Leia `frontend/AGENTS.md` antes de mexer no frontend.
