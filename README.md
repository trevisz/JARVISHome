# JARVIS Home e Automatic World Backup

Dois mods independentes para Minecraft 1.7.10, Forge 10.13.4.1614 e Java 8.

| Pasta | Mod | Propósito |
|---|---|---|
| `ForceField/` | JARVIS Home (`forcefield`) | Projetores de proteção, controle e logs do J.A.R.V.I.S. e integração opcional com Fisk/SIND. |
| `WorldBackup/` | Automatic World Backup (`worldbackup`) | Backups agendados do mundo do servidor, compactação RAR/ZIP e rotação. |

## Multiplayer

Os dois mods usam o servidor como autoridade para alterações e regras. Instale o mesmo JAR de cada mod usado no servidor Forge e em todos os clientes conectados. O JARVIS Home precisa Fisk's Superheroes e do heropack SIND no servidor e clientes apenas para exibir e controlar a Legião. O backup é criado no computador que hospeda o servidor.

## Build

Use Java 8. Gere JARs de runtime com `reobf` (não distribua a saída crua de `jar`):

```powershell
cd ForceField
.\gradlew.bat reobf
cd ..\WorldBackup
.\gradlew.bat reobf
```

Saídas: `ForceField/build/libs/forcefield-1.0.0.jar` e `WorldBackup/build/libs/worldbackup-1.0.0.jar`.

Veja [ForceField/README.md](ForceField/README.md) e [WorldBackup/README.md](WorldBackup/README.md) para as instruções detalhadas. As convenções de manutenção e a arquitetura estão em [CHATGPT.md](CHATGPT.md).

### Ajustes recentes da Legião

Os Holographic Display Stands permanecem vazios e sem skin atribuída. As unidades andam em terra usando navegação nativa e voam quando o dono voa. A busca por alvos ocorre a cada 10 ticks para reduzir trabalho no servidor.
