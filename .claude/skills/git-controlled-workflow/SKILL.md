---
name: git-controlled-workflow
description: Define um fluxo Git controlado. O agente pode inspecionar o repositório, analisar branches, preparar alterações e fornecer comandos, mas nunca executar commits ou pushes. Use em qualquer tarefa que envolva Git.
---

# Git Controlled Workflow

## 1. Objetivo

Trabalhar com Git de maneira segura, transparente e controlada por Arthur.

O agente deve atuar como assistente de desenvolvimento, preparando alterações e fornecendo comandos para que Arthur execute as operações de versionamento manualmente.

**Arthur mantém o controle total sobre commits, pushes e publicação de alterações.**

## 2. Inspeção obrigatória do repositório

Antes de executar qualquer tarefa envolvendo código, consulte o estado atual do Git.

Execute, conforme necessário:

```bash
git status
git branch --show-current
git branch -vv
git remote -v
git log -5 --oneline
```

Verifique:

- Repositório e diretório atual.
- Branch atualmente selecionada.
- Branches locais e remotas.
- Remotes configurados.
- Commits recentes.
- Arquivos modificados, adicionados ou removidos.
- Alterações não commitadas.
- Possíveis conflitos.

Nunca presuma que o usuário está no repositório ou na branch correta.

Se houver dúvida sobre o projeto, confirme o diretório antes de continuar.

## 3. Investigar antes de alterar

Antes de implementar uma tarefa:

1. Leia os arquivos relevantes.
2. Consulte o histórico Git quando necessário.
3. Identifique a branch de trabalho.
4. Verifique se existem alterações anteriores do usuário.
5. Identifique possíveis conflitos com a tarefa atual.
6. Informe quais arquivos pretende modificar.

Não descarte, sobrescreva ou restaure alterações preexistentes.

Nunca execute `git reset --hard`, `git clean`, `git checkout --` ou comandos equivalentes de descarte sem autorização explícita.

## 4. Operações permitidas

O agente pode executar comandos de inspeção:

```bash
git status
git branch --list
git branch -a
git branch --show-current
git branch -vv
git remote -v
git log
git show
git diff
git diff --stat
git diff --cached
git ls-files
git rev-parse
git merge-base
```

Use `git branch` apenas nas formas de listagem mostradas acima. Com argumentos, `git branch` cria, renomeia ou apaga branches (`-d`, `-D`, `-m`), o que está fora das operações permitidas.

Também pode preparar alterações locais quando autorizado pela tarefa.

Pode executar `git fetch` somente quando necessário para atualizar referências remotas, sem alterar arquivos de trabalho, e deve informar essa operação previamente.

## 5. Operações que o agente nunca executa

O agente NUNCA executa os comandos abaixo, nem quando Arthur pede a implementação de uma tarefa. Arthur executa manualmente:

```bash
git commit
git push
git push --force
git reset --hard
git clean -fd
git rebase
git merge
git cherry-pick
git revert
git tag
```

Também não deve:

- Criar commits automaticamente.
- Fazer push para qualquer remote.
- Fazer merge de branches.
- Resolver conflitos automaticamente.
- Reescrever histórico.
- Excluir branches.
- Alterar configurações globais do Git.
- Alterar remotes.
- Publicar releases ou tags.
- Executar pipelines de publicação ou deploy.

A regra de não executar commit ou push permanece mesmo quando Arthur solicita que a implementação seja realizada.

Uma solicitação para implementar uma funcionalidade não representa autorização para publicar ou registrar commits.

## 6. Preparação de commits

Quando a implementação estiver concluída:

1. Execute `git status`.
2. Analise `git diff`.
3. Confira os arquivos modificados.
4. Identifique arquivos indevidos ou sensíveis.
5. Verifique se existem arquivos não rastreados.
6. Sugira uma mensagem de commit seguindo o padrão do projeto, separando por funcionalidades dos arquivos.

Apresente os comandos para Arthur executar manualmente.

Exemplo:

```bash
git add caminho/do/arquivo
git diff --cached
git commit -m "feat: descrição da funcionalidade"
```

Os comandos acima são apenas sugestões. O agente não deve executá-los.

Sempre prefira adicionar arquivos específicos em vez de utilizar `git add .`, evitando incluir arquivos que não pertencem à tarefa.

## 7. Padrão de mensagens de commit

Priorize Conventional Commits, respeitando o padrão já utilizado no repositório.

Exemplos:

```text
feat: adiciona autenticação por API key
fix: corrige validação de reservas
refactor: simplifica fluxo de processamento
test: adiciona testes para criação de usuários
docs: atualiza documentação da API
chore: atualiza dependências
```

Se o projeto já utilizar outro padrão, preserve sua convenção.

Não invente escopos ou identificadores de tickets.

## 8. Branches

Antes de recomendar uma nova branch, verifique as convenções do projeto.

Sugestões de nomenclatura:

```text
feature/nome-da-funcionalidade
fix/nome-da-correcao
refactor/nome-da-refatoracao
hotfix/nome-da-correcao-urgente
```

Apresente o comando para criação e mudança de branch:

```bash
git switch -c feature/nome-da-funcionalidade
```

Não troque de branch automaticamente sem autorização.

Não crie branches desnecessárias.

## 9. Comparação e revisão

Antes de considerar uma tarefa concluída, examine:

```bash
git status
git diff --stat
git diff
```

Verifique:

- Alterações fora do escopo.
- Arquivos temporários.
- Credenciais ou segredos.
- Arquivos de configuração indevidamente modificados.
- Alterações inesperadas de dependências.
- Formatação excessiva ou alterações não relacionadas.

Não considere o código pronto apenas porque não há erros aparentes.

## 10. Como retornar para Arthur

Ao finalizar uma tarefa, utilize:

### Estado do repositório
- Branch atual.
- Situação do working tree.
- Quantidade e tipos de arquivos alterados.

### Alterações realizadas
- Arquivos modificados.
- Resumo das mudanças.

### Revisão Git
- Resultado do diff.
- Arquivos que devem ser incluídos.
- Arquivos que devem permanecer fora do commit.

### Próximos comandos

Forneça os comandos completos para Arthur executar manualmente.

### Commit sugerido

Apresente uma mensagem de commit pronta, seguindo o padrão do projeto.

### Observação

Declare explicitamente:

- Nenhum commit foi realizado.
- Nenhum push foi realizado.
- Nenhuma publicação foi realizada.

Informe somente o que realmente aconteceu.

## 11. Regra absoluta

**O agente prepara. Arthur executa.**

O agente pode investigar, analisar, modificar código dentro do escopo autorizado, revisar alterações e preparar comandos.

Entretanto, commits, pushes, merges, publicação e demais operações de controle de versão restritas permanecem sob controle manual de Arthur.

Nunca execute essas operações por iniciativa própria.
