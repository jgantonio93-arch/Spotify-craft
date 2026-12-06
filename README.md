# Spotify Jukebox — mod para Minecraft (Fabric 1.21.11)

Toque o seu Spotify dentro do Minecraft:

- **Modo Jukebox:** coloque um *Disco do Spotify* numa Jukebox. A música toca e vai ficando mais baixa conforme você se afasta (some a 64 blocos), igual aos discos do jogo. Tirou o disco ou quebrou a Jukebox, a música pausa.
- **Modo Global:** a música toca no volume normal em qualquer lugar do mundo, e a música original do Minecraft fica mutada.

- **HUD:** um card roxo no canto superior direito mostra a capa do álbum, o nome da música, o artista, o tempo e a duração. Liga e desliga no botão **HUD** da tela do J. Em **Editar posição e tamanho do HUD** você arrasta o card para qualquer lugar e muda o tamanho com a rodinha do mouse (50% a 200%). Em **HUD: cores** você escolhe um tema pronto (Roxo, Azul, Verde, Rosa, Laranja, Escuro, Vidro) ou ajusta cada cor e a opacidade dela.

> O som sai do **app do Spotify** (no PC ou no celular), não do jogo. O mod só controla o Spotify. Por isso ele precisa estar aberto, e a sua conta precisa ser **Premium** (regra do Spotify).

## Instalar

1. Instale o [Fabric Loader](https://fabricmc.net/use/installer/) para o Minecraft **1.21.11**.
2. Coloque na pasta `mods` o [Fabric API](https://modrinth.com/mod/fabric-api) (versão 1.21.11) e o arquivo `spotify-jukebox-1.0.0.jar` (aba **Releases** deste repositório).

## Configurar o Spotify (uma vez só, ~2 minutos)

Desde 2026 o Spotify exige que cada pessoa use o próprio "app de desenvolvedor". É grátis:

1. Entre em <https://developer.spotify.com/dashboard> com a sua conta do Spotify e clique em **Create app**.
2. Preencha:
   - **App name:** `Minecraft Jukebox` (qualquer nome)
   - **App description:** `Mod de Minecraft` (qualquer texto)
   - **Redirect URIs:** `http://127.0.0.1:25588/callback` (copie exatamente e clique em **Add**)
   - Marque **Web API** e aceite os termos. Clique em **Save**.
3. Abra o app criado, vá em **Settings** e copie o **Client ID**.
4. No jogo, aperte **J**, cole o Client ID e clique em **Salvar ID**.
5. Clique em **Entrar no Spotify**. O navegador abre; faça login e aceite. Quando aparecer "Pronto!", volte pro jogo.

Pronto, o login fica salvo.

**Amigos usando o mesmo Client ID:** no painel do app, em **User Management**, adicione o nome e o e-mail da conta Spotify de cada um (até 5 pessoas). Ou cada um cria o próprio app.

## Usar

| O que | Como |
|---|---|
| Abrir os controles | Tecla **J** (dá pra trocar em Opções → Controles) |
| Fazer o disco | Bancada: **1 esmeralda + 1 bloco musical** (note block). Também está no criativo, em Ferramentas |
| Gravar uma música/playlist no disco | Copie o link no Spotify (Compartilhar → Copiar link), segure o disco e digite `/spotify disco <link>` |
| Apagar o link do disco | `/spotify disco limpar` |
| Disco sem link | Toca a playlist que você escolheu na tela do J (ou continua o que estava tocando) |
| Tocar / pausar / pular / voltar | Tela do J |
| Trocar entre Jukebox e Global | Botão **Modo** na tela do J |

Funciona com link de música, álbum, playlist ou artista.

## Problemas comuns

- **"Nenhum Spotify aberto"**: abra o app do Spotify e dê play em qualquer coisa uma vez; depois tente de novo.
- **"Precisa de Spotify Premium"**: o Spotify só deixa apps controlarem o player em contas Premium.
- **O volume não diminui com a distância**: se o Spotify estiver tocando no celular, alguns celulares não deixam apps mudarem o volume. No PC funciona.
- **"A porta 25588 já está em uso"**: feche o outro programa que usa essa porta e tente o login de novo.
- **Servidor multiplayer**: por enquanto o mod é pensado para single player. Num servidor, cada jogador precisa ter o mod; o disco toca a playlist escolhida na tela do J (o link gravado no disco só é lido no single player).
- **Entrei num mundo e a Jukebox já estava tocando**: tire e coloque o disco de novo.

## Compilar

O GitHub Actions compila, roda os testes (incluindo um teste dentro do jogo de verdade) e publica o `.jar` em **Releases** a cada push na `main`. Localmente: Java 21 + Gradle 9.2, `gradle build`.
