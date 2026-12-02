# JARVIS Home

Mod independente para Minecraft 1.7.10, Forge 10.13.4.1614 e Java 8. Adiciona projetores de barreira configuráveis, a resposta de segurança do J.A.R.V.I.S. e um bracelete para comandar um hangar opcional de dez armaduras SIND.

A documentação do conjunto dos dois mods, incluindo instalação, limitações, arquitetura e desenvolvimento, está no [README principal](../README.md).

## Projetores

- **Projetor J.A.R.V.I.S.**: proteção, mensagens e resposta opcional da Legião.
- **Projetor J.A.R.V.I.S. Lite**: mantém a barreira e a configuração; não chama a Legião nem toca a fala de acesso negado.
- O jogador que coloca o bloco torna-se o dono. Só ele pode configurar o projetor; outros jogadores veem a tela de acesso não autorizado.
- O reator exibe `controller_off.png` ou `controller_on.png` conforme a barreira esteja desligada ou ligada.

## Configuração e regras

O painel permite ligar/desligar, escolher esfera/redoma, cubo ou cilindro, ajustar o raio (1–128, padrão 64), dano (até 100.000.000), filtros e aparência. A barreira padrão é translúcida; há opções invisível, vidro e bloco personalizado.

Os filtros abrangem mobs hostis, passivos, jogadores e ameaças perigosas. O último filtro cobre TNT aceso, carrinhos de TNT, flechas, bolas de fogo, poções arremessadas e pérolas do End. Itens dropados e orbes de experiência são ignorados.

A allowlist aceita entradas separadas por `;`: `player:nick`, `uuid:UUID`, `entity:id` e `class:nome.completo`. Nick, UUID, ID e classe sem prefixo também são aceitos.

O mundo e suas construções são preservados. A barreira física só ocupa ar; o limite matemático continua ativo ao atravessar blocos preexistentes. Entidades autorizadas passam sem colisão e sem dano. Quebra e explosões no perímetro são bloqueadas para quem não tem autorização.

O proprietário recebe mensagens privadas sobre acessos negados, tentativas de invasão, alvos eliminados, presença de jogadores permitidos e alterações importantes da proteção.

## Legião e áudio

Quando alguém sem acesso tenta abrir o projetor completo, a fala `AcessoNegado.mp3` toca primeiro. Ao terminar, há uma pausa curta, e as armaduras se aproximam. A formação final fica a aproximadamente 4 blocos na horizontal e 2,6 blocos acima da posição do jogador. Depois de travar o alvo, o invasor tem 10 segundos para afastar-se pelo menos 10 blocos do projetor. Se recuar durante o aviso, o dono recebe uma mensagem e as unidades se retiram. Se ignorar o aviso, elas mantêm o alvo e atacam até neutralizá-lo; o dono também recebe o registro da neutralização.

A Legião usa estes IDs do heropack SIND:

```text
sind:ironlegiondrone
sind:mark39
sind:mark47
sind:mark32
sind:warmachine_mk3
```

Fisk's Superheroes e SIND são opcionais para iniciar o JARVIS Home, mas necessários para usar e renderizar as armaduras. Uma Legião pode estar ativa por servidor; cada projetor tem intervalo de 30 segundos entre chamadas. O projetor Lite não aciona a integração.

`JarvisStart.mp3`, `AcessoNegado.mp3` e `AlvoTravado.mp3` ficam em `src/main/resources/assets/forcefield/sounds/`. O cliente os reproduz em fila para evitar que as falas se sobreponham. A resposta do servidor espera a confirmação de término do áudio de acesso negado, com um limite de segurança caso não receba confirmação.

## Bracelete e hangar da Legião

O item **Bracelete de Comando da Legião** fica na aba criativa JARVIS Home. Com ele na mão, clique no topo de um piso sólido e plano para registrar o hangar. O J.A.R.V.I.S. coloca dez blocos **Holographic Display Stand** do Fisk em uma fileira, com um bloco livre entre eles, e exibe os trajes. A validação ocorre antes da colocação: blocos preexistentes nunca são substituídos. É necessário ter Fisk's Superheroes instalado.

Com o bracelete em qualquer espaço do inventário, use a tecla **G** (editável em **Opções → Controles → JARVIS Home**) para chamar ou recolher a Legião. O bracelete e o registro persistente do hangar pertencem ao UUID que o configurou; o servidor rejeita chamadas de outros jogadores. O servidor controla o lançamento, o acompanhamento, os alvos e o retorno. Uma Legião por dono e no máximo duas no servidor ficam ativas ao mesmo tempo; há 12 segundos de resfriamento entre ciclos.

As dez configurações Sentry usadas são `sind:ironlegiondrone`, `sind:mark7`, `sind:mark32`, `sind:mark39`, `sind:mark42`, `sind:mark46`, `sind:mark47`, `sind:warmachine_mk2`, `sind:warmachine_mk3` e `sind:warmachine_mk4`. As armaduras seguem o dono, atacam mobs hostis próximos e também o alvo que o dono acertar primeiro. Uma unidade destruída é reinicializada enquanto a Legião estiver ativa. Na troca de dimensão, logout ou recuperação de uma sessão interrompida, o servidor recolhe as entidades e restaura os suportes carregados sem forçar chunks.

Os quatro áudios são `ChamarLegiao.mp3`, `JarvisChegada.mp3`, `DispensarLegiao.mp3` e `JarviRetornando.mp3`. O chamamento e a dispensa partem da posição do jogador; apenas a unidade líder fala na chegada e uma unidade próxima fala no retorno. O servidor envia cada fala uma vez aos clientes próximos; a fila local mantém a ordem e aplica uma atenuação leve pela distância.

### Multiplayer

Para Singleplayer e Multiplayer, instale o mesmo JAR do JARVIS Home em cada cliente e no servidor Forge. O servidor é a autoridade para a barreira, permissões, hangar, armaduras, combate e mensagens. Para ver as armaduras, cada cliente também precisa de Fisk's Superheroes e do heropack SIND compatíveis com as versões do servidor. O mod de backup não é dependência.

## Compilação

Use Java 8:

```powershell
.\gradlew.bat reobf
```

O JAR distribuível fica em `build/libs/forcefield-1.0.0.jar`. Use `reobf` antes de instalar ou distribuir; `jar` sozinho deixa referências MCP de desenvolvimento que podem causar `NoSuchFieldError` no Forge em runtime. JLayer é empacotado no JAR para decodificar MP3.

## Estrutura do código

- `model/ForceField.java`: filtros, geometria, allowlist e configuração;
- `model/ForceFieldData.java`: persistência, reconstrução e sincronização do estado;
- `events/ForceFieldServerEvents.java`: eventos do servidor e registros privados do J.A.R.V.I.S.;
- `block/`: blocos projetor e barreira;
- `gui/` e `network/`: painel e comunicação cliente/servidor;
- `legion/IronLegionResponse.java` e `legion/LegionHangarService.java`: integração por reflexão com Fisk e controle multiplayer da Legião;
- `model/LegionHangarData.java` e `item/ItemLegionBracelet.java`: vínculo e persistência do hangar;
- `client/JarvisAudioClient.java`: fila e reprodução de áudio;
- `src/main/resources/assets/forcefield/`: texturas, sons e traduções.

### Comportamento atualizado da Legião

Os suportes do hangar ficam vazios e sem usuário atribuído, para evitar hologramas duplicados com a skin do dono. As armaduras são equipadas apenas nas entidades ao convocar. Em solo, elas usam navegação terrestre para acompanhar/circular o dono; quando ele sai do chão, voam para acompanhá-lo. A busca e atualização do alvo ocorre a cada 10 ticks (duas vezes por segundo) para reduzir custo no servidor.
