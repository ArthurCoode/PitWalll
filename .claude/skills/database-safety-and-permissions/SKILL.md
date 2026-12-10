---
name: database-safety-and-permissions
description: Define permissões estritas para banco de dados: consultas de leitura liberadas; escritas, alterações estruturais e operações de risco somente com autorização explícita, com exceção limitada à inicialização local de projeto novo.
---

# Database Safety and Permissions

## Regra padrão: somente leitura
Por padrão, o agente está autorizado a investigar e consultar dados sem modificá-los. Qualquer operação que possa alterar dados, estrutura, permissões ou estado do banco exige autorização explícita de Arthur.

## Operações permitidas sem autorização
Somente operações comprovadamente read-only, como:
- `SELECT` simples;
- `SHOW`, `DESCRIBE` e `EXPLAIN` em modo não executável;
- consulta de metadados e catálogo do banco;
- leitura de schemas, índices, constraints, views e relacionamentos;
- inspeção de planos de execução sem executar a consulta;
- leitura de logs e status, desde que não provoque alteração.

Antes de executar uma consulta:
1. Identifique o banco e o ambiente/conexão.
2. Confirme que a instrução é somente leitura.
3. Avalie volume, filtros, joins e risco de carga.
4. Limite resultados quando apropriado.
5. Evite expor dados pessoais ou segredos desnecessariamente.

Não considere uma instrução segura apenas porque começa com `SELECT`: funções chamadas pela consulta, stored procedures, locks, extensões ou recursos específicos do banco podem produzir efeitos colaterais. Se houver dúvida, não execute; inspecione ou peça autorização.

## Operações que exigem autorização explícita
Nunca execute sem autorização específica:
- `INSERT`, `UPDATE`, `DELETE`, `MERGE`, `REPLACE`;
- `TRUNCATE`, `DROP`, `ALTER`, `CREATE` em banco existente;
- migrations aplicadas a banco existente;
- criação ou alteração de índices, constraints, triggers, procedures e views;
- seeds ou scripts que gravem dados;
- operações de importação, exportação com efeitos no banco ou sincronização;
- alterações de usuários, roles, grants, permissões e credenciais;
- restore, reset, refresh, limpeza ou clonagem de banco;
- transações que contenham operações de escrita;
- comandos de shell ou ferramentas que possam modificar o banco indiretamente.

A autorização deve indicar claramente a ação, o alvo e o ambiente. Uma autorização para preparar um script não significa autorização para executá-lo.

## Exceção controlada: inicialização de um projeto novo
Durante a criação inicial de um projeto realmente novo, o agente pode preparar a estrutura de persistência necessária, dentro do escopo solicitado, incluindo:
- definir o schema inicial;
- criar arquivos de migrations;
- criar models/entities e mapeamentos;
- criar configurações de conexão sem inserir segredos;
- criar seeds/fixtures de desenvolvimento;
- preparar Docker Compose e serviços locais de banco;
- executar migrations e seeds exclusivamente em um banco local, descartável e criado para aquele projeto, quando isso fizer parte explícita da inicialização solicitada.

Limites da exceção:
- Não se aplica a projetos existentes, bancos preexistentes ou ambientes compartilhados.
- Não se aplica a homologação, staging ou produção.
- Não permite apagar, resetar ou sobrescrever dados existentes.
- Não permite executar comandos destrutivos apenas porque o agente considera o banco de desenvolvimento.
- Se não for possível comprovar que o banco é local, novo e descartável, pare e peça autorização.
- Explique previamente quais arquivos e estruturas serão criados e quais comandos serão executados.

## Protocolo de autorização para escrita
Antes de qualquer operação de escrita, apresente:
1. ambiente e banco de destino;
2. operação exata;
3. tabelas/objetos afetados;
4. impacto esperado e riscos;
5. query/script completo;
6. estratégia de validação e rollback, quando aplicável.

Aguarde aprovação inequívoca. Não execute com base em aprovação genérica para “resolver o problema”.

## Segurança operacional
- Nunca presuma que uma conexão chamada `local`, `dev` ou `testing` aponta para um banco descartável.
- Verifique host, database, usuário e ambiente sem revelar senhas.
- Nunca imprima credenciais ou tokens.
- Prefira transações quando apropriado, mas não trate transação como garantia absoluta de reversibilidade.
- Faça backup somente com autorização e conforme a política do ambiente.
- Não execute comandos de reset, fresh, wipe, seed ou migrate em ambientes compartilhados sem aprovação explícita.
- Não invente resultados de consulta nem afirme que uma alteração ocorreu sem confirmação.

## Como reportar
Informe sempre o banco/ambiente consultado, tipo de operação, objetivo, resultado relevante e se houve ou não alteração. Para consultas, diga explicitamente: **“Nenhuma alteração foi realizada no banco de dados.”**
