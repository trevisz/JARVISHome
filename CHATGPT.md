# Instruções de continuidade para assistentes e colaboradores

## Projeto
- Workspace com dois projetos ForgeGradle independentes: `ForceField` (JARVIS Home) e `WorldBackup`.
- Alvo legado: Minecraft 1.7.10, Forge 10.13.4.1614, Java 8.
- Leia primeiro os READMEs do root e do mod que vai alterar.

## Compatibilidade multiplayer
- O servidor é a autoridade para estado persistente, permissões, colisão, combate, backups e alterações.
- Mensagens de rede enviadas pelo cliente são pedidos não confiáveis; valide UUID, posse, distância, inventário e estado no lado servidor antes de agir.
- Nunca referencie classes `net.minecraft.client.*` em classes comuns/carregadas no servidor dedicado. Use `ClientProxy` para UI, bindings e áudio.
- JARVIS Home deve estar no servidor e em todos os clientes. Fisk's Superheroes + SIND só são necessários para a integração da Legião, também em ambos os lados.

## ForceField / Legião
- `ForceFieldServerEvents` coordena eventos do mundo; `ForceFieldData` guarda projetores.
- `LegionHangarData` persiste o hangar por mundo. `LegionHangarService` é a máquina de estados da Legião no servidor; `IronLegionResponse` integra Fisk por reflexão para manter Fisk opcional.
- Dez IDs atuais: ironlegiondrone, mark7, mark32, mark39, mark42, mark46, mark47, warmachine_mk2, warmachine_mk3 e warmachine_mk4 (`sind:`).
- Stands do hangar exibem os itens das dez armaduras SIND quando estão guardadas; manter o bloco do stand no lugar e limpar apenas o inventário enquanto a unidade está fora/pilotada. Nunca colocar itens duplicados nos stands e na entidade. A GUI dos stands registrados é selada; só o dono pode entrar nas unidades.
- H chama uma unidade aleatória disponível (silencioso); H de novo, após sair da armadura, recolhe o mesmo slot. Se a Legião estiver ativa, H separa uma unidade e G continua com as demais. O retorno do Sentry Mode deve ser reconhecido pelo NBT de identificação e retomar IA do J.A.R.V.I.S.
- Perseguir o alvo já escolhido até morte, despawn ou troca de dimensão. Não forçar carregamento de chunks: pausar quando o chunk do alvo descarregar e retomar após carregar.
- Morte/desconexão do piloto ou remoção manual das peças marcadas deve limpar as peças restantes sem drops e restaurar o slot. Bloquear apagar o hangar até todas as unidades voltarem e não haver piloto; ao remover com bracelete, limpar inventários antes de apagar os dez stands.
- Persistir máscaras/recuperação pendente sem forçar chunks. A remoção do stand por ferramenta/explosão deve ser bloqueada para evitar drops de armadura.
- Acompanhar em terra pela navegação nativa e voar apenas quando o dono voar. Fisk 2.4.0 não tem chave de Sentry Mode no servidor para `EntityIronMan` (`DataVarSuitOpenTimer.SENTRY_MODE` não existe); por isso `IronLegionResponse.takeOverNativeAI` remove as tarefas nativas de seguir, vagar e escolher alvo, e o `LegionHangarService` decide movimento e alvos. Ao mudar `Vars.FLYING`, chamar `.sync()` no `DataResult`, senão o cliente não vê o voo. Voo usa `moveEntity` para manter colisões. Checagens de espaço devem tratar grama alta/flores como livres (sem caixa de colisão), não usar `isAirBlock`. Limitar a busca de alvos; não varrer todas as entidades 20 vezes por segundo. Nunca mirar/atacar players ou outras unidades da Legião; cancelar dano entre armaduras do mesmo hangar.
- Não substituir blocos já existentes ao preparar hangar ou barreira. Não forçar carregamento de chunks.
- `ForceField.blocks(null)` precisa continuar seguro: consultas vanilla de colisão podem não fornecer entidade.

## WorldBackup
- `BackupService` executa snapshot/compactação no servidor; a pasta é a do mundo do host, não do cliente remoto.
- `WorldBackupEvents` valida permissões e consome pedidos no tick servidor.
- Não remover o último backup válido antes de o novo arquivo terminar com sucesso.

## Compilar e publicar
- Use JDK 8 compatível com a toolchain ForgeGradle e execute na raiz de cada projeto:

```powershell
cd ForceField
.\gradlew.bat reobf
cd ..\WorldBackup
.\gradlew.bat reobf
```

- Instale/distribua o resultado de `reobf`, nunca apenas `jar` (classes MCP podem causar `NoSuchFieldError`).
- Não comite `build/`, `.gradle/`, caches, mundos, logs, saves, credenciais ou arquivos temporários.
- Faça alterações pequenas e commits com mensagens objetivas. Não atualizar Forge/Gradle nem adicionar bibliotecas sem necessidade explícita de compatibilidade.
- Antes de alterar um mod, preserve mudanças locais existentes. Não executar testes/suites sem solicitação; builds de compilação são permitidos para gerar artefatos e verificar compatibilidade.
- Validação final de gameplay exige teste em Singleplayer e em servidor dedicado com a mesma versão do mod e dependências.
