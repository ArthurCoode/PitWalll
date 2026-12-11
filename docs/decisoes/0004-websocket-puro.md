# 0004 — WebSocket puro, sem STOMP

**Status:** aceita

## Contexto
O painel recebe atualizações contínuas (snapshot e depois deltas) e envia comandos de replay (play, pause, velocidade). Cada conexão pertence a exatamente uma sala. O Spring oferece dois caminhos: WebSocket puro (`WebSocketHandler`) ou STOMP sobre WebSocket, com roteamento por destino (`/topic/rooms/{id}`).

## Decisão
WebSocket puro em `/ws/rooms/{roomId}`, com mensagens JSON do contrato da seção 5 do plano.

## Alternativas
- **STOMP:** traz assinaturas por tópico e broker embutido. Mas aqui não há tópicos dinâmicos (a sala vem na URL), o cliente precisaria de uma biblioteca STOMP e o snapshot por conexão exigiria uma mensagem dirigida a um usuário, que é mais difícil de ordenar com os deltas.
- **SSE + REST para comandos:** mais simples de passar por proxies, mas são dois canais. Continua como plano B se o WebSocket der problema no deploy.

## Consequências
- O navegador usa a API nativa `WebSocket`, sem dependência extra.
- O protocolo fica sob nosso controle: snapshot com `seq`, deltas filtrados por `seq`, pedido de `RESYNC` quando há buraco.
- Precisamos implementar o que o STOMP daria pronto: fan-out por sala (`RoomHub`/`RoomChannel`) e proteção contra cliente lento (`ConcurrentWebSocketSessionDecorator` com limite de tempo e buffer).
