# Pacote histórico embutido e Dev Mode

Decisões aprovadas pelo Pedro em 28/12/2026:

1. Dev Mode em `app/src/main`, disponível também em builds de produção.
2. Acesso por sete toques consecutivos no bloco da versão da tela de
   histórico, sem feedback visual ou tátil durante a contagem.
3. Acesso temporário, só em memória: sair do Dev Mode (ou o processo
   morrer) exige os sete toques novamente. Sem persistência, sem menu.
4. Todos os 145 commits originais, incluindo internos e experimentais,
   permanecem no histórico técnico.
5. E-mails noreply ocultos na interface (nunca renderizados, buscados ou
   copiados); preservados apenas como metadado de rastreabilidade no
   detalhe embutido.
6. Registro local de builds instalados adiado para etapa futura.
7. Builds oficiais regeneram o pacote automaticamente no CI a partir do
   commit do build, preservando os dados de origem curados e sem incluir
   registros fictícios de builds locais.

## Arquivos

- `curated.json` — dados de origem preservados: changelog público
  aprovado (11 versões, 113 itens, numeração histórica intacta), análise
  e papel dos 145 commits, prestação de contas dos pushes e registros de
  builds conhecidos.
- `generate.py` — gerador (somente biblioteca padrão do Python). Lê o
  git alcançável de `--ref`, mescla a curadoria por hash e escreve
  `app/src/main/assets/history/` (meta, changelog, índice, detalhe,
  diffs em um único `diffs.patch.dat` com índice de offsets e builds
  conhecidos). Commits posteriores à curadoria entram como
  "não catalogado", sem versão associada e sem análise inventada.
- Os assets versionados no repo são a linha de base dos 145 commits
  (`origin/main` em `899099b`). No CI, o workflow regenera o pacote do
  commit exato do build antes de compilar e verifica que
  `meta.commit_fonte == github.sha`.

## Regenerar localmente

```sh
python3 tools/history/generate.py --ref origin/main
```

O gerador falha se o changelog divergir de 11/113, se algum commit
curado não estiver alcançável, se a ordem dos 145 originais mudar, ou se
a varredura de segredos encontrar padrão proibido (chaves, tokens,
chave privada, `.env` real, atribuições literais sensíveis).

## Identidade de build

O CI injeta via ambiente, e o Gradle grava em `BuildConfig`: versão
pública (`VERSION_NAME`), `VERSION_CODE`, `CI_RUN_NUMBER`,
`CI_RUN_ATTEMPT`, `GIT_SHA` completo, `GIT_BRANCH`, `BUILD_TIME_UTC`,
`BUILD_ORIGIN` (além de evento, build type, applicationId, árvore suja
e head de PR quando houver). A tupla distingue cada compilação,
inclusive reexecuções do mesmo commit (attempt e timestamp diferem).
Builds locais caem em defaults honestos (`unknown`/`local`), sem
proveniência inventada.
