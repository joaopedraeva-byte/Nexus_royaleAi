# Nexus Royale Android

Projeto Android nativo em Kotlin. O aplicativo captura a tela somente após autorização MediaProjection e exibe uma janela flutuante de sugestões. Não automatiza toques e não usa AccessibilityService.

## Requisitos
- Android 8.0 (API 26) ou superior; compilação com SDK 35 e Java 17.
- A permissão "Exibir sobre outros apps".
- Autorização MediaProjection a cada sessão de captura.
- PNGs de cartas em `app/src/main/assets/cards/`.

## Catálogo de imagens
Coloque imagens PNG individuais, preferencialmente recortes quadrados da arte/ícone exatamente como aparece na mão, em:
`app/src/main/assets/cards/`
O nome do arquivo será usado como nome da carta. Exemplo: `Cavaleiro.png`.

O reconhecimento é por hash perceptual simples, não um modelo treinado. Imagens completas de cartas, artes com fundos diferentes ou recortes desalinhados podem não ser reconhecidos.

## Limitações conhecidas
- A leitura de tropas, construções, posições, vida das torres e cronômetro não está implementada de forma confiável. Não há detector visual treinado no projeto.
- A estimativa de elixir é heurística por cor e depende de tema, escala e layout.
- Elixir adversário é uma estimativa de regeneração. O custo de cartas adversárias não é deduzido automaticamente, pois a identificação de tropas no campo não é confiável.
- O rastreio de ciclo/arquetipo só usa cartas adicionadas ao histórico interno; a captura não consegue inferir com precisão o deck adversário.
- O "aprendizado" é uma tabela local de valores que precisa receber feedback de resultado. Não aprende automaticamente a partir de vitória/derrota sem dados de jogadas.
- A captura de tela contínua aumenta consumo de bateria e pode ser limitada pelo fabricante. A taxa é de até 2 quadros/s e cai para aproximadamente 1 quadro/s em estado térmico moderado.
- Android 14/15 exige que o serviço MediaProjection seja iniciado corretamente em primeiro plano. O usuário deve iniciar a sessão pela tela do app e aceitar o diálogo do sistema.

## Compilar sem PC
O workflow `.github/workflows/build-apk.yml` compila um APK debug ao enviar o projeto para GitHub. Abra Actions > Build Android APK > último workflow > Artifacts > Nexus-Royale-debug-apk e baixe o ZIP com `app-debug.apk`.

## Instalação
Baixe o APK no celular, abra-o e permita a instalação pelo navegador/gerenciador de arquivos quando o Android solicitar. O APK de debug é assinado com chave de debug gerada pelo Gradle e serve para instalação e testes.
