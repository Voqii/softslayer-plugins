# Run once: /function classpvp:remove_class_blocks
# Removes the command blocks that used to hand out ClassPvP class items (KitPvP kit pads do that now).
# Leaves the spreadplayers blocks (arena drop + arena switch) and the trident lightning blocks alone.
# Loads the class rooms first, the removal runs a second later.
execute in minecraft:world_classpvp run forceload add 39 14 81 66
schedule function classpvp:remove_class_blocks_now 20t
tellraw @s {"text":"Loading the class rooms, removing the old class command blocks in 1 second...","color":"yellow"}
