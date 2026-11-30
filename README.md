# RGB USB Keyboard — Bluetooth HID

Transforma um celular Android em um teclado Bluetooth HID para Windows 11. O PC recebe as teclas diretamente pelo perfil Bluetooth HID; não há programa receptor para instalar no Windows.

## Recursos
- App Android nativo em Java.
- Teclado QWERTY horizontal com visual RGB neon.
- Perfil oficial `BluetoothHidDevice` (Android API 28+).
- Pressionar/soltar teclas, modificadores, teclas de função e setas.
- Som de clique e vibração opcionais.
- Status de registro HID, pareamento e conexão.
- GitHub Actions para compilar e publicar o APK como artefato e Release por tag.
- Sem bibliotecas externas.

## Requisitos
- Android 9 (API 28) ou superior.
- Bluetooth clássico no celular.
- O fabricante/firmware precisa disponibilizar o perfil Bluetooth HID Device. Nem todos os modelos Android expõem esse perfil.
- Windows 11 com Bluetooth.
- Compilação local: Android Studio, JDK 17 e Android SDK Platform 35. O GitHub Actions prepara tudo automaticamente.

## Como usar
1. Instale o APK.
2. Ligue o Bluetooth do celular.
3. Abra o RGB USB Keyboard e conceda a permissão **Dispositivos por perto**.
4. Aguarde o status **HID PRONTO**.
5. Toque em **TORNAR DETECTÁVEL** e aceite a solicitação do Android.
6. No Windows 11: **Configurações → Bluetooth e dispositivos → Adicionar dispositivo → Bluetooth**.
7. Escolha o nome Bluetooth anunciado pelo celular (por exemplo, o nome do modelo do telefone) e conclua o pareamento. O serviço HID será anunciado como teclado.
8. Volte ao app. O status deverá mostrar **CONECTADO AO WINDOWS**. Toque nas teclas.

O Android limita a detecção a até 5 minutos. Se o Windows não encontrar o telefone, toque novamente em “Tornar detectável”.

## Layout
O app envia códigos físicos HID. O caractere final é interpretado pelo layout ativo no Windows (por exemplo, Português Brasil ABNT2 ou Inglês US). Configure o idioma/layout correto no Windows para pontuação e acentos.

## Compilar no Android Studio
1. Abra esta pasta no Android Studio.
2. Use JDK 17 e aguarde a sincronização.
3. Execute **Build → Build APK(s)**.
4. O APK Debug estará em `app/build/outputs/apk/debug/app-debug.apk`.

Este pacote não inclui o Gradle Wrapper JAR. Para compilar localmente, instale Gradle 8.9 e execute `gradle :app:assembleDebug` na pasta do projeto. O workflow do GitHub instala Gradle 8.9 automaticamente.

## GitHub Actions
1. Crie um repositório GitHub vazio.
2. Extraia o ZIP, abra o terminal na pasta do projeto e execute:
   ```bash
   git init
   git add .
   git commit -m "Initial RGB USB Keyboard"
   git branch -M main
   git remote add origin https://github.com/SEU_USUARIO/RGB-USB-Keyboard.git
   git push -u origin main
   ```
3. Abra **Actions → Android APK**.
4. Baixe o artefato `RGB-USB-Keyboard-debug-apk` quando a execução terminar.
5. Para criar uma Release:
   `git tag v1.0.0`
   `git push origin v1.0.0`
   A Release incluirá o APK Debug gerado pelo workflow.

## Limitação técnica
O app usa a API pública `BluetoothHidDevice`, disponível desde Android 9. O suporte real depende da implementação Bluetooth do fabricante. O app verifica se consegue acessar e registrar o perfil e exibe erro quando o sistema não oferece suporte. Não há promessa de compatibilidade universal com todos os aparelhos.


## APK dentro do ZIP
O ZIP contém o código-fonte e o workflow, não um APK pré-compilado. O APK Debug é gerado pelo GitHub Actions após o primeiro push. Ele é assinado com a chave de depuração automática do Android Gradle Plugin, adequada para instalação e teste, não para publicação na Play Store.
