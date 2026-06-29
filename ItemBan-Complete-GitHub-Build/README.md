# ItemBan

Simple server-side Fabric mod for Minecraft 1.21.11.

## Commands

- `/itemban <item>` - ban an item, for example `/itemban minecraft:elytra`
- `/itemban hand` - ban the item in your main hand
- `/itemunban <item>` - unban an item
- `/itemunban hand` - unban the item in your main hand
- `/itembanlist` - show banned items
- `/itemban reload` - reload `config/itemban.json`

Commands require OP level 4.

## Config

Generated at:

`config/itemban.json`

Example:

```json
{
  "deleteItems": true,
  "notifyPlayers": true,
  "notifyAdmins": true,
  "inventoryCheckTicks": 5,
  "bannedItems": [
    "minecraft:elytra"
  ]
}
```

## Build on GitHub

1. Create a new GitHub repository.
2. Upload all files from this project.
3. Go to the **Actions** tab.
4. Click **Build ItemBan JAR**.
5. Click **Run workflow**.
6. Open the completed run.
7. Download the artifact named **ItemBan-JAR**.
8. Put `itemban-1.0.0.jar` in your server `mods` folder.

## Notes

This mod is designed to be server-side only. Players do not need it installed on their clients.
