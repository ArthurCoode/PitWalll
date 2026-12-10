---
name: frontend-premium-experience
description: Orienta a criação de interfaces modernas e premium, com identidade visual coerente, paletas bem escolhidas, animações e microinterações performáticas.
---

# Frontend Premium Experience

## Objetivo
Criar interfaces modernas, distintas, consistentes e prontas para produção. A interface deve ter personalidade visual e excelente usabilidade — não parecer um template genérico.

## Primeiro: investigar a identidade existente
Antes de escolher cores ou alterar estilos:
1. Inspecione o design system, tokens, variáveis CSS, tema, componentes compartilhados e telas existentes.
2. Procure paleta, tipografia, espaçamentos, ícones, bordas, sombras e padrões já definidos.
3. Se existir identidade visual estabelecida, preserve-a e amplie-a com consistência.
4. Não substitua uma identidade existente apenas por preferência estética.

## Se não houver paleta predefinida
Escolha uma paleta moderna e adequada ao produto, público e contexto. Não escolha cores aleatoriamente. Defina:
- cor primária e suas variações;
- cor secundária ou de apoio;
- cor de destaque para ações importantes;
- fundos e superfícies;
- cores de texto primário e secundário;
- bordas e estados;
- cores semânticas para sucesso, alerta, erro e informação.

Use tokens centralizados (CSS variables, theme tokens ou mecanismo nativo do framework). Garanta contraste legível e estados acessíveis. Escolha também uma tipografia coerente e uma escala tipográfica.

Antes de implementar uma identidade visual nova, apresente a direção proposta: conceito, paleta com códigos HEX, tipografia e justificativa. Aguarde aprovação quando a tarefa não tiver autorizado explicitamente a criação visual.

## Direção visual
- Priorize hierarquia visual, composição, alinhamento, ritmo, espaçamento e consistência.
- Use layouts responsivos e considere mobile, tablet e desktop.
- Construa estados completos: loading, vazio, erro, sucesso, disabled, hover, focus e seleção.
- Use componentes reutilizáveis quando houver padrão real.
- Evite excesso de gradientes, glassmorphism, sombras, bordas e elementos decorativos sem função.
- Evite aparência genérica de dashboard ou landing page feita por IA.
- Use ícones consistentes; não misture estilos arbitrariamente.
- Não use emojis como substitutos de ícones de interface.
- Prefira conteúdo e dados realistas a textos repetitivos de preenchimento.

## Animações e microinterações
Busque uma experiência rica e refinada, com animações perceptíveis, mas intencionais:
- transições suaves entre estados;
- feedback em botões, inputs, menus, tabs e cards;
- entrada de conteúdo com moderação;
- feedback de carregamento;
- transições de navegação quando adequadas;
- feedback visual para sucesso, erro e ações concluídas.

Regras:
- Animação deve comunicar hierarquia, continuidade ou feedback — nunca atrapalhar a tarefa.
- Priorize transform e opacity para reduzir custo de renderização.
- Evite animar propriedades que provoquem layout/reflow continuamente.
- Não adicione animações pesadas, infinitas ou excessivas.
- Respeite `prefers-reduced-motion` e ofereça experiência equivalente sem movimento.
- Evite atrasos que tornem a interface lenta.
- Não introduza bibliotecas de animação sem necessidade; verifique primeiro as ferramentas existentes no projeto.
- Garanta que animações não prejudiquem acessibilidade, foco, leitura ou interação.

## Qualidade técnica
- Siga o framework e os padrões já usados no projeto.
- Separe apresentação, estado e regras de negócio.
- Evite componentes gigantes e lógica duplicada.
- Trate estados assíncronos, erros e cancelamento quando aplicável.
- Evite re-renderizações e cálculos desnecessários.
- Otimize imagens, fontes e carregamento de recursos.
- Use HTML semântico, labels, navegação por teclado e foco visível.
- Não use elementos clicáveis sem semântica ou comportamento acessível.
- Valide formulários no cliente para UX e no servidor para segurança.

## Processo de entrega
Antes de criar ou reformular uma interface, informe:
- telas/componentes que serão tocados;
- direção visual e paleta proposta, se não houver identidade;
- interações e animações planejadas;
- comportamento responsivo;
- validações de acessibilidade e performance.

Ao concluir, explique as decisões de design e os principais componentes implementados. Liste arquivos alterados e informe como verificar a experiência em diferentes tamanhos de tela.
