# Spotify Jukebox — design (curto)

## Intenção
Mod Fabric para Minecraft 1.21.11 (linha 1.21.x) que deixa o jogador ouvir o próprio Spotify dentro do jogo: saindo de uma Jukebox (com volume por distância) ou em modo global, como trilha sonora.

## Objetivos
- Login no Spotify a partir do jogo (OAuth PKCE, navegador abre, token salvo).
- Item "Disco do Spotify" que guarda um link (música, álbum ou playlist) e toca na Jukebox.
- Modo Jukebox: volume do Spotify cai com a distância (alcance de 64 blocos, igual ao vanilla); para ao tirar o disco ou ao quebrar a Jukebox.
- Modo Global: toca em qualquer lugar em volume normal; música vanilla do Minecraft mutada.
- Tela de controle (tecla, padrão J): tocar/pausar, pular, voltar, escolher playlist, trocar modo, login.

## Não-objetivos
- Multiplayer sincronizado (versão futura).
- Áudio passando pelo motor de som do jogo (impossível sem violar DRM/termos do Spotify).

## Anti-objetivos
- Usar librespot ou qualquer forma de extrair o áudio do Spotify.
- Spam de chamadas à API (o volume é atualizado no máximo a cada ~1 s e só quando muda ≥ 5%).

## Restrições
- Spotify Premium obrigatório; app do Spotify aberto (PC ou outro dispositivo).
- Cada usuário (ou grupo de até 5) cria seu próprio Client ID no Spotify for Developers (regras de fev/2026). O mod tem tela/config para colar o Client ID. Redirect URI: `http://127.0.0.1:25588/callback`.
- Ambiente de build sem acesso ao Maven do Fabric: compilação via GitHub Actions.

## Abordagens consideradas
1. **Controlar o app do Spotify pela Web API (escolhida)** — legal, simples, funciona com Premium.
2. librespot embutido tocando no motor de som do jogo — descartado: viola os termos e pode banir a conta.
3. Web Playback SDK em navegador embutido — descartado: pesado (precisa de Chromium no jogo) e frágil.

## Decisões do jogador
Fabric, 1.21.11/1.21.x, os dois modos, disco com link, controle no jogo, single player primeiro.

## Decisões minhas (podem ser corrigidas)
- Disco do Spotify: receita sem forma com **1 esmeralda + 1 bloco de nota (note block)** (barato, sem precisar achar disco). O link é gravado segurando o disco e usando `/spotify disco <link>` (comando sem precisar de cheats). Disco sem link toca a playlist escolhida na tela do mod.
- Por baixo, o disco usa uma "música de jukebox" silenciosa e muito longa, então a Jukebox vanilla cuida de inserir, ejetar, partículas e redstone; o mod só escuta os eventos de tocar/parar.
- Volume por distância: linear de 100% (≤ 4 blocos) até 0% (64 blocos).
- Mappings: Mojang oficiais; Java 21.
