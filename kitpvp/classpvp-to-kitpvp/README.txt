ClassPvP -> KitPvP (SlayerPVP 2.4.2-voqii)

What changes for players: nothing visible. Same lobby, same 18 class signs, same class items, same arena
switch buttons. Behind it, KitPvP now hands out the class (so kills/deaths/levels count in KitPvP stats,
inventories stay with Multiverse-Inventories) instead of 140 item command blocks.

Install (needs one restart):
1. Stop the server. Back up plugins/KitPvP and the world_classpvp folder.
2. plugins/: remove the old KitPvP/SlayerPVP jar, add SlayerPVP-2.4.2-voqii.jar (also has Duels, see Duels-setup.txt).
3. plugins/KitPvP/kits/: put the 18 class files in. Keep your other kits there (Duels uses them too);
   with KitPadsOnly on, players in world_classpvp can only get the 18 classes from the plates anyway.
   Fighter.yml has the same name as KitPvP's stock Fighter kit and replaces it.
4. plugins/KitPvP/config.yml: apply config-changes.yml.
5. world/datapacks/: copy the classpvp-kitpvp folder into the MAIN world's datapacks folder.
6. Start the server, then in console once:  function classpvp:remove_class_blocks
   (it removes the 140 old item command blocks in the class rooms; arena drop + arena switch blocks stay)
7. Optional afterwards: delete the classpvp-kitpvp datapack folder, it has done its job.

Players need kp.kit.* (or kp.kit.<class>) to pick classes, e.g. on default.

Notes:
- Gunslinger's Apple Pie used a sound that 26.3 removed (block.sand.wind), so its command block has been
  failing on prod and nobody got the pie. The kit uses block.sand.idle instead.
- The kits folder is shared by every KitPvP arena and by Duels. If another world still runs KitPvP with a
  different kit called Fighter, say so before installing.
