# JARVIS Home — Estado, pendências e feedback do usuário

Este arquivo registra o estado de continuidade do projeto e deve ser lido junto com o [README.md](README.md) e o [CHATGPT.md](CHATGPT.md).

## Documentação existente

- `README.md` descreve os dois mods, instalação, uso e dependências.
- `ForceField/README.md` detalha o projetor, o bracelete e a Legião.
- `CHATGPT.md` documenta arquitetura, multiplayer, termos técnicos usados no código e cuidados para futuras alterações. Ele funciona como nota técnica para colaboradores e assistentes, não como glossário formal.

## Estado atual

- O repositório tem dois projetos independentes: `ForceField` (JARVIS Home) e `WorldBackup`.
- A versão local de JARVIS Home é `1.2.0`. O código da Legião foi alterado para retirar o “seguir dono” nativo do Fisk, distribuir as unidades em setores ao redor do jogador, navegar no chão, voar com o estado nativo `FLYING` do Fisk e limitar a perseguição de um alvo às três unidades mais próximas.
- A chamada H/solo usa uma aproximação de redocagem própria depois que o jogador sai da armadura. A checagem de chegada procura espaço aberto perto do jogador, em vez de usar o topo da coluna de terreno.
- A última compilação `reobf` foi concluída com sucesso. O artefato local está em `ForceField/build/libs/forcefield-1.2.0.jar`.
- **A lógica nova ainda não foi validada dentro do Minecraft.** Compilar prova que o código foi aceito pelo compilador; não prova que a movimentação ou a animação ficaram corretas no jogo.
- A versão não foi publicada. O teste visual e multiplayer precisa ocorrer antes de substituir a versão de release.

## Rodada de correções de 2026-12-17 (compilada, NÃO testada em jogo)

As causas abaixo foram confirmadas lendo o bytecode do `FiskHeroes-1.7.10-2.4.0.jar` instalado (`javap`), não por suposição:

1. **Sentry Mode nunca funcionou.** O código lia `DataVarSuitOpenTimer.SENTRY_MODE`, campo que não existe no Fisk 2.4.0; toda chamada `setSentryMode` era ignorada. Com isso as tarefas nativas do `EntityIronMan` continuavam ativas: `EntityAIIronManWander` (vagar aleatório), `EntityAINearestAttackableTarget`/`HurtByTarget`/`OwnerHurt*` (todas as dez escolhendo alvos sozinhas). Elas disputavam o movimento com a IA do mod, causando tremores, aproximação/afastamento e a unidade solo se afastando depois de pousar. Agora `takeOverNativeAI` remove seguir/vagar/alvos nativos; ficam só natação e os ataques nativos (que agem sobre o alvo que o mod define). As chamadas mortas de Sentry Mode foram removidas.
2. **Voo não aparecia no cliente.** `DataVar.set` do Fisk só grava no servidor e devolve um `DataResult`; o próprio Fisk chama `.sync()` nele. O mod não chamava, então os clientes nunca recebiam `FLYING` (sem propulsores/pose de voo). Agora sincroniza.
3. **"Fila indiana".** A navegação no chão usava multiplicador 0,85 sobre a velocidade 0,275 do Fisk; como a IA de mobs aplica a velocidade duas vezes, isso dava ~56% da velocidade de um jogador andando, e as armaduras ficavam para trás no rastro dele. Agora 1,2 (≈ andar) e 1,45 quando atrasadas. O anel também girava com a câmera do jogador (todas re-traçavam rota quando ele olhava para o lado); agora gira suavemente com a direção em que ele anda. Rosters parciais são espalhados no círculo inteiro.
4. **Chamada recusada em campo aberto.** As checagens usavam `isAirBlock` (grama alta/flores contam como bloco) e exigiam céu visível. Agora blocos sem colisão contam como livres e não há exigência de céu: ao ar livre as armaduras chegam voando; sob teto/construção/subterrâneo aparecem no chão perto do jogador. A unidade solo antes nascia 18 blocos à frente e 12 acima sem checar colisão (podia nascer dentro da terra).
5. **Rotas impossíveis.** Unidade presa 4 s sem avançar (com o dono a mais de 10 blocos), dentro de bloco ou a mais de 48 blocos é reposicionada perto do dono (como lobos). Chegada aérea bloqueada por copa/teto desiste após 2 s e pousa. A solo pousa direto no ponto à frente do dono após 1,5 s presa.
6. **Pouso.** Quando o dono pousa, as armaduras descem controladas até tocar o chão (o Fisk desliga `FLYING` ao tocar o chão), em vez de cair.
7. **Combate.** Atacantes em voo mantêm posição de tiro ao redor do alvo e olham para ele (antes olhavam na direção do dono). Dano de armaduras do hangar em qualquer jogador é cancelado. Mob que fere uma armadura vira alvo da missão (substitui a retaliação nativa removida).

Arquivos: `IronLegionResponse.java`, `LegionHangarService.java`, `ForceFieldServerEvents.java`. Build `reobf` OK → `ForceField/build/libs/forcefield-1.2.0.jar`.

## Pendências prioritárias

### 1. Corrigir e validar o comportamento visual da Legião

- Confirmar que as armaduras formam um perímetro distribuído e não uma fila atrás do jogador.
- Observar se as posições de patrulha parecem naturais durante caminhada, parada, curvas e mudanças de direção; ajustar setores, raio e frequência de patrulha com base no jogo.
- Validar se as armaduras deixam de disputar movimento com a IA do Fisk, sem tremores, teleporte, aproximação/afastamento repetido ou flicks verticais.
- Testar a navegação no chão em terreno irregular, vegetação, paredes, portas, escadas e espaços apertados. Impedir que insistam em uma rota impossível ou morram sufocadas.
- Testar voo do dono, pouso, água e retorno ao chão. Confirmar propulsores e orientação consistentes usando os assets e estados reais do Fisk/SIND instalado pelo usuário.
- Confirmar que o combate não quebra a formação: só as unidades escolhidas devem perseguir, atacar corretamente com melee/repulsores, não acertar aliadas e voltar ao perímetro quando o alvo acabar.

### 2. Validar chamada H e pilotagem

- Chamar a unidade solo, aproximar-se para entrar, sair usando Sentry Mode e confirmar que ela volta para uma posição acessível sem repelir o jogador.
- Repetir em locais abertos, sob teto, dentro de construções e em áreas subterrâneas. O aviso de chamada indisponível deve corresponder ao local do jogador e explicar quando realmente não houver rota de chegada.
- Confirmar que uma chamada recusada não consome, duplica ou perde a unidade no hangar.

### 3. Testar multiplayer e ciclo de recuperação

- Com a mesma versão de JARVIS Home, Fisk's Superheroes e SIND no servidor e nos clientes, testar chamadas G/H por dois jogadores e confirmar que apenas o dono controla as armaduras do seu hangar.
- Testar alvo distante, chunk descarregado e recarregado, mudança de dimensão, morte/desconexão do piloto e reinício do servidor. Não forçar carregamento de chunks.
- Verificar impacto de dez entidades ativas no TPS/uso do servidor.

### 4. Fechar a versão

- Corrigir as falhas observadas nos testes acima e recompilar com `reobf`.
- Atualizar README e notas de versão para descrever apenas comportamento realmente validado.
- Depois da validação em jogo, preparar/publicar o novo JAR no GitHub Releases. Até lá, tratar `1.2.0` como candidato local.

## Indignações e frustrações do usuário

O usuário está frustrado porque várias rodadas de alterações e compilações não produziram o comportamento prometido no jogo. O código parecia corrigido no papel, mas os testes mostraram problemas visíveis. Ele descreveu o resultado da Legião como “fila indiana”, reclamou que as tentativas anteriores estavam “fazendo cagada” e pediu uma IA decente, autônoma e natural.

As falhas concretas que motivaram essa frustração foram:

- As dez armaduras ficaram alinhadas atrás do jogador, em vez de espalhadas ao redor dele para proteger o perímetro.
- As armaduras oscilavam, davam flicks para cima/baixo, voavam de forma desigual ou pareciam presas a um ponto fixo do jogador.
- A unidade solo podia se afastar ou ficar inacessível depois que o jogador saía dela e reativava o Sentry Mode.
- Uma chamada foi recusada com “rota segura” mesmo em um local aparentemente aberto e com caminho livre.
- O usuário pediu voo visual real do Fisk, pouso e caminhada naturais. Apenas compilar ou alternar uma variável de voo não basta para afirmar que esse resultado foi alcançado.

## Como continuar sem repetir o problema

- Não declarar a IA “corrigida”, “natural” ou “validada” só porque o projeto compila. Diferenciar claramente compilação de teste em jogo.
- Não fazer outra rodada ampla de ajustes de movimento sem primeiro observar o comportamento atual no ambiente do usuário ou obter uma descrição/vídeo específico do defeito.
- Alterar uma causa de cada vez e manter o foco na Legião; evitar mudanças simultâneas no projetor, backup ou interface.
- Não controlar a tela do usuário. Se for necessário entrar no mundo, pedir que o usuário faça o teste e envie observação, vídeo ou logs.
- Não publicar a versão até o usuário confirmar que os testes Singleplayer e Multiplayer estão satisfatórios.

