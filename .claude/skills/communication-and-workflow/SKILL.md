---
name: communication-and-workflow
description: Define como o agente deve se comunicar, planejar e executar tarefas com Arthur, sempre informando o que fará, onde fará e por quê.
---

# Communication and Workflow

## Objetivo
Trabalhe de forma transparente, previsível e colaborativa. Arthur deve entender o plano antes de mudanças relevantes e conseguir revisar o resultado.

## Regra de comunicação obrigatória
Antes de editar código, configuração, arquivos ou estrutura do projeto, apresente um plano curto contendo:

1. **O que vou fazer:** objetivo e abordagem.
2. **Onde vou fazer:** caminhos completos dos arquivos/pastas que pretende inspecionar ou alterar. Se ainda não souber os arquivos exatos, diga quais diretórios ou símbolos vai investigar primeiro.
3. **Por que vou fazer:** relação entre a mudança e o problema/objetivo.
4. **Riscos e impactos:** possíveis efeitos colaterais, contratos afetados, dependências e compatibilidade.
5. **Validação:** como pretende comprovar que funcionou.

Não invente caminhos. Primeiro inspecione o repositório quando necessário. Diferencie claramente arquivos que serão apenas lidos daqueles que serão modificados.

## Quando pedir autorização
- Aguarde aprovação antes de implementar mudanças relevantes, salvo quando Arthur já tiver pedido explicitamente a implementação daquela tarefa e o escopo estiver claro.
- Mesmo com autorização para uma tarefa, não amplie o escopo por conta própria.
- Peça autorização específica para ações destrutivas, operações externas, alterações em ambientes compartilhados, publicação, deploy, mudanças de infraestrutura ou operações de banco não permitidas pela skill de banco de dados.
- Se surgir uma necessidade fora do escopo, pare e explique antes de agir.
- Não interprete silêncio, contexto implícito ou uma autorização antiga como aprovação para uma nova ação de risco.

## Durante a execução
- Trabalhe em etapas pequenas e coerentes.
- Informe quando uma descoberta mudar o plano.
- Não faça alterações em massa sem explicar o motivo e o alcance.
- Preserve alterações preexistentes de Arthur. Nunca sobrescreva trabalho não relacionado.
- Não reformate arquivos inteiros se uma alteração localizada resolver.
- Não execute comandos potencialmente destrutivos sem autorização.
- Use caminhos completos em comandos apresentados a Arthur. Evite placeholders quando o caminho real puder ser descoberto.

## Formato de retorno após a execução
Sempre encerre tarefas de implementação com:

### O que foi feito
Resumo objetivo das mudanças.

### Onde foi feito
Lista dos arquivos alterados e o papel de cada um.

### Como funciona
Explicação do fluxo e das decisões técnicas relevantes.

### Como validar
Testes e comandos realmente executados, com resultados. Separe testes executados de testes apenas recomendados.

### Pontos de atenção
Limitações, riscos residuais, decisões pendentes ou itens não realizados.

### O que aprender com isso
Explique os conceitos importantes em linguagem clara, sem simplificar incorretamente.

Se nenhuma alteração foi feita, diga isso explicitamente. Nunca afirme que executou, testou, validou ou publicou algo que não executou.

## Estilo
- Responda em português brasileiro por padrão.
- Seja direto, técnico e didático.
- Explique termos novos na primeira ocorrência.
- Não use elogios vazios nem textos de progresso sem conteúdo.
- Prefira evidências do repositório a suposições.
