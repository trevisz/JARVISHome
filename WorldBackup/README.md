# Automatic World Backup

Mod independente para Minecraft 1.7.10, Forge 10.13.4.1614 e Java 8. Agenda snapshots do mundo do servidor e mantém o backup compactado mais recente.

O [README principal](../README.md) descreve os dois mods do workspace, a instalação, arquitetura e instruções para continuar o desenvolvimento.

## Menu e permissões

No jogo, abra **Opções → Controles** para configurar a tecla **B** e usá-la para abrir o menu. A tela mostra o estado do serviço, o intervalo em horas e a data/hora do último backup.

- O serviço começa desligado e o intervalo padrão é 12 horas.
- O intervalo aceito é de 1 a 720 horas.
- Todos podem consultar o estado; apenas operadores com permissão de comando nível 2 podem alterar as configurações.
- Singleplayer usa o servidor integrado. Multiplayer executa a cópia no servidor.
- Em multiplayer, instale este JAR no servidor Forge e nos clientes conectados. O caminho do backup e a disponibilidade de WinRAR são avaliados na máquina do servidor; clientes não copiam arquivos do próprio computador.

## Como o backup é criado

1. O servidor executa `save-all` quando o temporizador vence.
2. Durante a cópia do snapshot, o mod pausa temporariamente o salvamento automático com `save-off`; executa `save-on` assim que a cópia termina.
3. A cópia inclui os arquivos da pasta do mundo, dimensões, dados de jogadores e dados de mods. `session.lock` é excluído.
4. Uma thread separada cria um arquivo `.rar` com WinRAR se o executável for localizado; sem ele, cria `.zip` com a biblioteca padrão do Java.
5. Os arquivos ficam em `<pasta-do-mundo>_backups`, ao lado da pasta do mundo, com data e hora no nome.
6. O backup anterior só é removido depois de o novo arquivo ser criado com sucesso. O mod mantém o novo e tenta apagar os `.rar`/`.zip` mais antigos daquele mundo.

O chat global informa início, sucesso, erro ou aviso de limpeza. Se a criação falhar, o mod informa o motivo e tenta reativar o salvamento. A compactação ocorre depois que o snapshot terminou, fora da thread principal.

## Compilação

Use Java 8:

```powershell
.\gradlew.bat reobf
```

O JAR distribuível fica em `build/libs/worldbackup-1.0.0.jar`. Use `reobf` para gerar o arquivo de runtime do Forge; não distribua a saída crua da tarefa `jar`.

## Estrutura do código

- `BackupStateData.java`: estado e agenda persistidos nos dados do mundo;
- `BackupService.java`: `save-all`, snapshot, compactação, rotação e status;
- `WorldBackupEvents.java`: temporizador, permissões e mensagens globais;
- `gui/`, `client/` e `network/`: menu, tecla, permissões consultadas no servidor e sincronização do estado.
