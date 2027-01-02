# Versionamento do Dipe Libris

A versão pública tem uma única fonte: `version.properties`, na raiz do
repositório (`versionName=X.Y.Z`).

## Como lançar uma versão

1. Escolha o próximo número semântico: correção pequena sobe o patch
   (`2.10.1`), conjunto novo de funcionalidades sobe o minor (`2.11.0`) e
   mudança grande de identidade ou comportamento sobe o major (`3.0.0`).
2. Atualize `versionName` em `version.properties`.
3. Substitua a entrada única de `tools/history/releases.json` pela
   atualização atual, com título, período real, `resumo`, pelo menos dois
   `destaques` e itens em linguagem do usuário, cada um com `detalhe`
   explicado. Não acumule versões antigas nesse arquivo.
4. Valide com `python3 tools/history/release_notes.py --validate-only`.
5. Faça commit e push. O CI valida tudo e nomeia o APK automaticamente.

## O que o CI garante

- `version.properties` precisa ser `X.Y.Z` e coincidir com a única versão
  de `tools/history/releases.json`; divergência ou histórico acumulado
  reprova o build.
- O Gradle lê `version.properties` para o `versionName` do APK, então
  Configurações e a tela de versão mostram o mesmo número.
- Nenhum histórico de versões, lista de commits ou pacote de diffs é
  embutido no APK. O CI reprova o build se `assets/history/` voltar.
- O `versionCode` continua monotônico (`1000 + github.run_number`), para o
  APK novo sempre instalar por cima do anterior.
- Depois de compilar, o CI confere o `versionName` real dentro do APK e
  renomeia o arquivo para `Dipe Libris vX.Y.Z.apk`. Esse é o nome do
  artifact baixado do GitHub Actions.
- As notas explicadas são obrigatórias e contêm somente a atualização
  atual. O CI publica essas notas no step summary e anexa
  `Dipe Libris vX.Y.Z - notas.md` como artifact ao lado do APK, com data,
  commit, versionCode e instruções para instalar por cima sem desinstalar.

Se a versão não mudar num push, o APK continua com o nome da versão atual;
quem distingue compilações da mesma versão é o `versionCode`, o número da
run e o commit registrado nas notas do CI.
