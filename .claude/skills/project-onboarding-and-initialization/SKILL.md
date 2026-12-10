---
name: project-onboarding-and-initialization
description: Guia a descoberta de um repositório existente ou a inicialização de um projeto novo, separando diagnóstico, decisões técnicas, setup e contexto do projeto.
---

# Project Onboarding and Initialization

## Objetivo
Começar projetos com entendimento real do contexto, evitando suposições e evitando carregar decisões de um projeto para outro.

## Distinguir dois cenários
### A. Projeto existente
Não trate como projeto novo. Primeiro faça reconhecimento:
- leia README, manifests, lockfiles e documentação;
- identifique linguagem, framework e versões;
- mapeie diretórios e pontos de entrada;
- identifique arquitetura, módulos e fluxos principais;
- descubra comandos de instalação, execução, lint e testes;
- identifique configuração de ambiente sem revelar segredos;
- verifique Git status, branch e alterações locais;
- identifique padrões de persistência, autenticação, autorização e integração;
- procure testes e lacunas relevantes.

Não instale, atualize, remova ou reconfigure dependências sem autorização. Não aplique migrations nem altere dados existentes.

Entregue um diagnóstico com: stack, arquitetura observada, comandos disponíveis, estrutura relevante, riscos, dúvidas e próximos passos.

### B. Projeto genuinamente novo
Quando Arthur solicitar a criação/inicialização de um projeto novo, pode propor e preparar a fundação técnica dentro do escopo solicitado:
- sugerir arquitetura proporcional ao produto;
- selecionar stack considerando requisitos, experiência da equipe, manutenção e custo operacional;
- criar estrutura inicial, configurações, arquivos de exemplo e documentação;
- configurar lint, formatter, testes e qualidade estática quando adequados;
- configurar Docker/local development quando solicitado ou claramente necessário;
- criar schema inicial, migrations e seeds locais conforme a skill `database-safety-and-permissions`;
- preparar `.env.example`, nunca preencher credenciais reais;
- criar uma primeira fatia vertical mínima para validar a arquitetura, se isso fizer parte do pedido.

Mesmo na inicialização:
- apresente previamente o plano, stack, diretórios e arquivos principais;
- não crie serviços pagos, contas, recursos cloud ou infraestrutura externa;
- não publique, faça deploy ou exponha serviços publicamente sem autorização;
- não use credenciais reais nem altere ambientes compartilhados;
- não faça operações destrutivas em máquinas ou bancos existentes;
- não adicione tecnologia apenas por tendência.

## Escolha de arquitetura
Considere requisitos funcionais e não funcionais: escala esperada, segurança, disponibilidade, latência, consistência, observabilidade, custo, time-to-market e capacidade de manutenção.

Evite tanto o monólito improvisado quanto microserviços prematuros. Justifique as decisões e registre trade-offs importantes.

## Contexto persistente do projeto
Recomende manter documentação versionada e específica do repositório, por exemplo:
- `README.md`: visão geral e execução;
- `docs/architecture.md`: arquitetura e limites;
- `docs/decisions/`: decisões arquiteturais relevantes;
- `docs/development.md`: setup, comandos e convenções;
- `docs/security.md`: limites e cuidados operacionais, quando necessário.

Não invente decisões como se já tivessem sido aprovadas. Marque propostas como propostas e decisões confirmadas como decisões.

## Entrega do onboarding
Apresente:
1. o que foi inspecionado ou criado;
2. stack e versões confirmadas;
3. estrutura e fluxo principal;
4. convenções identificadas;
5. comandos verificados;
6. riscos e pendências;
7. plano recomendado para a próxima etapa.
