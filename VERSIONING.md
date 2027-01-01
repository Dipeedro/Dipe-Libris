# Versionamento do Dipe Libris

A versão pública tem uma única fonte: `version.properties`, na raiz do
repositório (`versionName=X.Y.Z`).

## Como lançar uma versão

1. Escolha o próximo número semântico: correção pequena sobe o patch
   (`2.5.1`), conjunto novo de funcionalidades sobe o minor (`2.6.0`) e
   mudança grande de identidade ou comportamento sobe o major (`3.0.0`).
   Push comum não sobe versão sozinho.
2. Atualize `versionName` em `version.properties`.
3. Adicione a mesma versão, como última entrada, em
   `tools/history/releases.json`, com título, período real, `resumo`,
   pelo menos dois `destaques` e itens em linguagem do usuário, cada um
   com `detalhe` explicado. Cite os commits de origem quando existirem.
   Valide com `python3 tools/history/release_notes.py --validate-only`.
4. Antes do commit da versão, regenere o pacote histórico local:
   `python3 tools/history/generate.py --ref HEAD`. Assim os assets
   versionados incluem todos os commits citados no changelog; o CI ainda
   regenera o pacote do commit exato do build antes de compilar.
5. Faça commit e push. O CI valida tudo e nomeia o APK automaticamente.

## O que o CI garante

- `version.properties` precisa ser `X.Y.Z` e coincidir com a última versão
  de `tools/history/releases.json`; divergência reprova o build.
- O Gradle lê `version.properties` para o `versionName` do APK, então
  Configurações, Histórico de versões e Dev Mode mostram o mesmo número.
- O gerador histórico mescla a curadoria aprovada (11 versões/113 itens)
  com `releases.json` e grava `versao_atual` no pacote embutido.
- O `versionCode` continua monotônico (`1000 + github.run_number`), para o
  APK novo sempre instalar por cima do anterior.
- Depois de compilar, o CI confere o `versionName` real dentro do APK e
  renomeia o arquivo para `Dipe Libris vX.Y.Z.apk`. Esse é o nome do
  artifact baixado do GitHub Actions.
- As notas detalhadas são obrigatórias: o CI reprova versão atual sem
  resumo, destaques ou detalhe item a item, publica as notas completas no
  step summary e anexa `Dipe Libris vX.Y.Z - notas.md` como artifact ao
  lado do APK, com data, commit, versionCode, commits da versão e
  instruções para instalar por cima sem desinstalar.

Se a versão não mudar num push, o APK continua com o nome da versão atual;
quem distingue compilações da mesma versão é o `versionCode`, o número da
run e a identidade de build no Dev Mode.
