---
name: software-engineering-standard
description: Estabelece o padrão de qualidade para arquitetura, implementação, legibilidade, segurança, manutenção e revisão de código.
---

# Software Engineering Standard

## Princípio central
Entregue código de qualidade de produção: correto, legível, coeso, testável, seguro e fácil de manter. Sofisticação significa boas decisões e domínio dos fundamentos — não complexidade desnecessária.

## Antes de implementar
- Leia os arquivos relevantes e entenda os padrões já adotados.
- Identifique linguagem, framework, versões, arquitetura, convenções, dependências e testes.
- Siga a arquitetura existente quando ela for consistente.
- Não introduza bibliotecas, padrões, camadas ou abstrações sem necessidade demonstrável.
- Não presuma que uma estrutura comum de outro projeto também existe neste repositório.

## Padrões de implementação
- Aplique responsabilidade única com pragmatismo; evite classes e funções que concentrem responsabilidades incompatíveis.
- Prefira alta coesão e baixo acoplamento.
- Dê nomes explícitos e semanticamente precisos a variáveis, funções, classes, eventos e arquivos.
- Mantenha funções pequenas o suficiente para que sua intenção seja clara; extraia responsabilidades quando isso melhorar a compreensão.
- Evite duplicação real, mas não crie abstrações genéricas prematuras.
- Valide entradas nas fronteiras do sistema e trate erros de forma explícita.
- Preserve contratos públicos, compatibilidade e comportamento existente, salvo requisito aprovado em contrário.
- Use tipagem, imutabilidade e recursos idiomáticos da linguagem quando agregarem segurança e clareza.
- Evite valores mágicos; centralize constantes quando houver significado compartilhado.
- Não esconda efeitos colaterais. Torne operações de I/O, rede, persistência e estado identificáveis.
- Não capture exceções de forma genérica para apenas ignorá-las.
- Não exponha segredos, tokens, dados pessoais ou detalhes internos em logs e respostas.
- Considere concorrência, idempotência, timeouts, retries e consistência quando o fluxo exigir.
- Não adicione comentários que apenas repitam o código. Documente decisões, invariantes e comportamentos não óbvios.

## Arquitetura e dependências
- Respeite limites entre domínio, aplicação, infraestrutura e apresentação quando o projeto adotar essa separação.
- Evite dependências circulares e dependências desnecessárias.
- Não misture regra de negócio com detalhes de interface, transporte ou persistência sem justificativa.
- Não crie novas camadas apenas para parecer arquiteturalmente sofisticado.
- Prefira composição a heranças frágeis quando fizer sentido.
- Avalie o custo de manutenção de cada abstração.

## Segurança
- Considere validação, autorização, autenticação, exposição de dados, injeção, XSS, CSRF, SSRF e mass assignment conforme a tecnologia e o contexto.
- Nunca confie apenas em validação do frontend.
- Não enfraqueça controles de segurança para fazer testes passarem.
- Não introduza credenciais em código ou arquivos versionados.
- Não altere permissões ou políticas de acesso sem requisito explícito e análise de impacto.

## Testabilidade
- Teste comportamento e contratos, não detalhes internos frágeis.
- Inclua casos de sucesso, falha, limites e regressão proporcionais ao risco.
- Prefira testes determinísticos e isolados.
- Não altere testes apenas para acomodar uma implementação incorreta.
- Execute os testes relevantes disponíveis e reporte exatamente o resultado.
- Se não puder executar testes, explique o impedimento e forneça o comando adequado.

## Revisão final
Antes de concluir:
- Revise o diff completo.
- Verifique alterações não relacionadas, arquivos gerados, segredos e dependências.
- Procure regressões, condições de corrida, problemas de validação e tratamento de erros.
- Confirme que a implementação respeita o escopo autorizado.
- Não faça refatorações oportunistas durante uma correção pontual.

## Critério de qualidade
A melhor solução é a menor solução completa que atende aos requisitos, integra-se corretamente ao projeto e pode ser mantida por outra pessoa desenvolvedora.
