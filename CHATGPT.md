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
- Stands do hangar devem permanecer vazios e sem atribuir usuário ao holograma; as entidades vestem os itens de armadura ao spawnar. Isso evita hologramas duplicados com skin do jogador.
- Acompanhar em terra pela navegação nativa e voar apenas quando o dono voar. Limitar a busca de alvos; não varrer todas as entidades 20 vezes por segundo. Nunca mirar/atacar players ou outras unidades da Legião.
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
