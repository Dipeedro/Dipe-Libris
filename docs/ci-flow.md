# Fluxo de entrega CI-first

Desde a 2.11.3, a entrega do Dipe Libris roda assim: a implementação é
feita localmente sem compilar, os testes rodam no GitHub Actions, e o APK
só é gerado depois que o recorte de testes da entrega passa.

## Como uma entrega funciona

1. Implementar a mudança numa branch de trabalho com nome `caju/...`,
   sem rodar Gradle local.
2. Atualizar `.github/ci-test-classes.txt` com as classes de teste que
   cobrem o que mudou, junto do código, no mesmo commit.
3. Subir a versão em `version.properties`, atualizar os testes que fixam
   a versão e substituir a entrada única de
   `tools/history/releases.json` pelas notas só da atualização atual.
4. Push da branch. O workflow `CI targeted tests`
   (`.github/workflows/ci-tests.yml`) roda só o recorte, sem gerar APK.
5. Ler o resultado da run e o relatório publicado como artifact. Se
   falhar, corrigir na branch e repetir o push até ficar verde.
6. Com a branch verde, juntar na `main` e dar push. O workflow
   `Build Debug APK` roda o mesmo recorte primeiro e o job do APK só
   começa depois que ele passa.
7. Entregar o link exato da run principal. A validação visual e de uso
   continua sendo no aparelho, instalando o APK por cima do atual.

## Como escolher o recorte

O recorte é a lista de classes em `.github/ci-test-classes.txt`, uma por
linha, com o nome completo da classe. Linhas vazias e comentários com
`#` são ignorados.

Escolher as classes ligadas ao que a entrega mexeu, mais
`com.example.VersionInfoTest` sempre, porque toda entrega sobe a versão.
Recorte pequeno e relevante roda em poucos minutos. Arquivo ausente,
vazio ou com classe que não existe faz o CI falhar alto de propósito:
nunca passar sem testar.

Para rodar um recorte avulso sem mexer no arquivo, disparar o workflow
`CI targeted tests` manualmente e preencher o campo de classes separadas
por vírgula ou espaço. O campo sobrescreve o arquivo naquela run.

## Quando o recorte falha

A run fica vermelha e o relatório JUnit sai como artifact
`targeted-test-reports-<número da run>`, mesmo em falha. O resumo da run
mostra as classes do recorte, o comando, a duração e o código de saída.
Corrigir na branch e dar push de novo. Nada entra na `main` com recorte
vermelho, e o APK não é gerado a partir de código que não passou.

## Suíte completa

A suíte completa roda fora do caminho de cada entrega, no workflow
`Full unit test suite` (`.github/workflows/full-suite.yml`): manual,
quando alguém disparar, e agendada uma vez por semana, domingo às 6h no
horário de Brasília. Ela não bloqueia entrega nenhuma.

Estado conhecido em 02/01/2027, medido na run 212: 829 testes, 55
falhas. A auditoria classificou só 2 como defeito real conhecido, no
`CoverPipelineForensicTest`, pré-existente. Outras 15 são testes
desatualizados, 8 de freshness de autor e 7 de UI e tipografia. As 38
restantes são efeito de ordem e estado compartilhado dentro da suíte
completa: as classes amostradas passam isoladas no mesmo runner, como
provou o diagnóstico da run 53317231596. Os timeouts dessas falhas
somam cerca de 21 minutos dos 25 da suíte, então sem elas a completa
custaria algo entre 4 e 6 minutos.

Enquanto esses grupos não zeram, a suíte completa agendada vai aparecer
vermelha. Isso é o estado real registrado, não um alarme novo a cada
semana. O portão de cada entrega é o recorte, e a completa volta a ser
candidata a portão quando estiver verde de forma estável.

## Limitações honestas

O recorte depende de quem implementa escolher as classes certas. Uma
regressão fora do recorte pode passar até a suíte completa agendada
pegar, ou até alguém notar no aparelho. O fluxo troca a espera longa do
teste local por esse risco controlado, com a completa semanal como rede
de segurança e o recorte sempre versionado junto da entrega, para a
escolha ficar visível no diff.
