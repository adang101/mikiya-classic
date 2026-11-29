#!/usr/bin/env python3
"""Generates blockstates, models, lang, recipes, loot tables and tags (stdlib only).

Usage: python3 tools/generate_data.py
"""
import json
import os

RES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "common", "src", "main", "resources")
A = os.path.join(RES, "assets", "mikiya")
D = os.path.join(RES, "data")
MOD = "mikiya"


def w(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(obj, f, indent=2)
        f.write("\n")


STATIONS = ["soup", "utensils", "veggie_crate", "drink_crate"]
STATION_NAMES = {
    "soup": "Soup Refill", "utensils": "Utensils", "veggie_crate": "Veggie Crate", "drink_crate": "Drink Crate",
}
COUNTERS = ["pass_counter", "service_counter"]
CUBE_ALL = ["shabu_wall", "cherry_accent", "gold_trim", "white_tile", "veggie_bar", "drink_bar", "time_clock",
            "host_stand", "pos_terminal", "dish_return", "tray_rack"] + \
           ["food_station_" + s for s in STATIONS]
FLAT_ITEM_BLOCKS = ["restroom_marker", "entrance_marker", "break_room_marker", "spill", "dirty_dishes"]
ALL_BLOCKS = CUBE_ALL + COUNTERS + ["red_seat", "iron_hot_pot", "shabu_table", "mess_obstacle"] + FLAT_ITEM_BLOCKS
MESS = ["spill", "mess_obstacle", "dirty_dishes"]
ITEMS = ["raw_beef_plate", "raw_pork_plate", "raw_chicken_plate", "seafood_plate", "fried_buns",
         "sushi_plate", "soup_refill", "utensils", "veggie_crate", "drink_crate", "mop", "restaurant_deed",
         "order_slip", "plated_dish", "dirty_plate_stack", "serving_tray", "birthday_cake"]


def cube_with_uv(frm, to, tex):
    """Cuboid with sensible per-face UVs (crops by size)."""
    x0, y0, z0 = frm
    x1, y1, z1 = to
    return {"from": frm, "to": to, "faces": {
        "down": {"texture": "#" + tex, "uv": [x0, z0, x1, z1]},
        "up": {"texture": "#" + tex, "uv": [x0, z0, x1, z1]},
        "north": {"texture": "#" + tex, "uv": [x0, 16 - y1, x1, 16 - y0]},
        "south": {"texture": "#" + tex, "uv": [x0, 16 - y1, x1, 16 - y0]},
        "west": {"texture": "#" + tex, "uv": [z0, 16 - y1, z1, 16 - y0]},
        "east": {"texture": "#" + tex, "uv": [z0, 16 - y1, z1, 16 - y0]},
    }}


def main():
    # ---- blockstates + block models
    for b in ALL_BLOCKS:
        if b == "red_seat":
            w(f"{A}/blockstates/{b}.json", {"variants": {
                "facing=north": {"model": "mikiya:block/red_seat"},
                "facing=east": {"model": "mikiya:block/red_seat", "y": 90},
                "facing=south": {"model": "mikiya:block/red_seat", "y": 180},
                "facing=west": {"model": "mikiya:block/red_seat", "y": 270}}})
        else:
            w(f"{A}/blockstates/{b}.json", {"variants": {"": {"model": f"mikiya:block/{b}"}}})

    for b in CUBE_ALL:
        w(f"{A}/models/block/{b}.json", {"parent": "minecraft:block/cube_all", "textures": {"all": f"mikiya:block/{b}"}})
    for c in COUNTERS:
        w(f"{A}/models/block/{c}.json", {
            "parent": "minecraft:block/cube_bottom_top",
            "textures": {"top": f"mikiya:block/{c}_top", "bottom": f"mikiya:block/{c}_side",
                         "side": f"mikiya:block/{c}_side"}})
    w(f"{A}/models/block/shabu_table.json", {
        "parent": "minecraft:block/cube_bottom_top",
        "textures": {"top": "mikiya:block/shabu_table_top", "bottom": "mikiya:block/shabu_table_side",
                     "side": "mikiya:block/shabu_table_side"}})
    w(f"{A}/models/block/red_seat.json", {
        "parent": "minecraft:block/block",
        "textures": {"seat": "mikiya:block/red_seat", "particle": "mikiya:block/red_seat"},
        "elements": [cube_with_uv([0, 0, 0], [16, 8, 16], "seat"), cube_with_uv([0, 8, 12], [16, 16, 16], "seat")]})
    w(f"{A}/models/block/iron_hot_pot.json", {
        "parent": "minecraft:block/block",
        "textures": {"pot": "mikiya:block/iron_hot_pot", "particle": "mikiya:block/iron_hot_pot"},
        "elements": [cube_with_uv([2, 0, 2], [14, 8, 14], "pot"), cube_with_uv([2, 8, 2], [14, 10, 14], "pot")]})
    w(f"{A}/models/block/mess_obstacle.json", {
        "parent": "minecraft:block/block",
        "textures": {"all": "mikiya:block/mess_obstacle", "particle": "mikiya:block/mess_obstacle"},
        "elements": [cube_with_uv([1, 0, 1], [15, 15, 15], "all")]})
    w(f"{A}/models/block/spill.json", {
        "parent": "minecraft:block/block",
        "textures": {"all": "mikiya:block/spill", "particle": "mikiya:block/spill"},
        "elements": [cube_with_uv([0, 0, 0], [16, 1, 16], "all")]})
    w(f"{A}/models/block/dirty_dishes.json", {
        "parent": "minecraft:block/block",
        "textures": {"all": "mikiya:block/dirty_dishes", "particle": "mikiya:block/dirty_dishes"},
        "elements": [cube_with_uv([3, 0, 3], [13, 3, 13], "all")]})
    for m in ("restroom_marker", "entrance_marker", "break_room_marker"):
        w(f"{A}/models/block/{m}.json", {
            "parent": "minecraft:block/block",
            "textures": {"all": f"mikiya:block/{m}", "particle": f"mikiya:block/{m}"},
            "elements": [cube_with_uv([0, 0, 0], [16, 1, 16], "all")]})

    # ---- item models
    for b in ALL_BLOCKS:
        if b in FLAT_ITEM_BLOCKS:
            w(f"{A}/models/item/{b}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"mikiya:block/{b}"}})
        else:
            w(f"{A}/models/item/{b}.json", {"parent": f"mikiya:block/{b}"})
    for i in ITEMS:
        w(f"{A}/models/item/{i}.json", {
            "parent": "minecraft:item/handheld" if i == "mop" else "minecraft:item/generated",
            "textures": {"layer0": f"mikiya:item/{i}"}})

    # ---- lang
    lang = {"itemGroup.mikiya.main": "Mikiya Classic: Shabu Rush"}
    names = {
        "shabu_wall": "Shabu Wall", "cherry_accent": "Cherry Accent", "gold_trim": "Gold Trim",
        "white_tile": "White Tile", "red_seat": "Red Seat", "iron_hot_pot": "Iron Hot Pot",
        "shabu_table": "Shabu Table", "veggie_bar": "Veggie Bar", "drink_bar": "Drink Bar",
        "restroom_marker": "Restroom Marker", "entrance_marker": "Entrance Marker",
        "break_room_marker": "Break Room Marker", "time_clock": "Time Clock", "spill": "Spill",
        "mess_obstacle": "Mess Obstacle", "dirty_dishes": "Dirty Dishes",
        "host_stand": "Host Stand", "pos_terminal": "POS Terminal", "pass_counter": "Pass Counter",
        "service_counter": "Service Counter", "dish_return": "Dish Return", "tray_rack": "Tray Rack",
    }
    for s in STATIONS:
        names["food_station_" + s] = "Food Station: " + STATION_NAMES[s]
    for b in ALL_BLOCKS:
        lang[f"block.{MOD}.{b}"] = names[b]
    item_names = {
        "raw_beef_plate": "Raw Beef Plate", "raw_pork_plate": "Raw Pork Plate",
        "raw_chicken_plate": "Raw Chicken Plate", "seafood_plate": "Seafood Plate",
        "fried_buns": "Fried Buns", "sushi_plate": "Sushi Plate", "soup_refill": "Soup Refill",
        "utensils": "Utensils", "veggie_crate": "Veggie Crate", "drink_crate": "Drink Crate",
        "mop": "Mop", "restaurant_deed": "Restaurant Deed",
        "order_slip": "Order Slip", "plated_dish": "Plated Dish", "dirty_plate_stack": "Dirty Plate Stack",
        "serving_tray": "Serving Tray", "birthday_cake": "Birthday Cake",
    }
    for i in ITEMS:
        lang[f"item.{MOD}.{i}"] = item_names[i]
    lang[f"entity.{MOD}.customer_villager"] = "Customer"
    lang[f"entity.{MOD}.chef_villager"] = "Chef"
    lang[f"entity.{MOD}.seat"] = "Seat"
    # subtitles of the custom sounds (event table lives in generate_sounds.py)
    import sys
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    from generate_sounds import EVENTS
    for ev, (_files, subtitle, _stream) in EVENTS.items():
        if subtitle:
            lang[f"subtitles.{MOD}.{ev}"] = subtitle
    w(f"{A}/lang/en_us.json", lang)

    # ---- loot tables
    for b in ALL_BLOCKS:
        if b in MESS:
            loot = {"type": "minecraft:block", "pools": []}
        else:
            loot = {"type": "minecraft:block", "pools": [{
                "rolls": 1.0, "bonus_rolls": 0.0,
                "entries": [{"type": "minecraft:item", "name": f"{MOD}:{b}"}],
                "conditions": [{"condition": "minecraft:survives_explosion"}]}]}
        w(f"{D}/{MOD}/loot_tables/blocks/{b}.json", loot)

    # ---- tags
    axe = ["shabu_table", "cherry_accent", "red_seat", "mess_obstacle", "veggie_bar", "drink_bar"]
    pick = [b for b in ALL_BLOCKS if b not in axe]
    w(f"{D}/minecraft/tags/blocks/mineable/pickaxe.json", {"replace": False, "values": [f"{MOD}:{b}" for b in pick]})
    w(f"{D}/minecraft/tags/blocks/mineable/axe.json", {"replace": False, "values": [f"{MOD}:{b}" for b in axe]})

    # ---- recipes
    def ing(x):
        return {"tag": x[1:]} if x.startswith("#") else {"item": x}

    def shapeless(name, ingredients, result, count=1):
        w(f"{D}/{MOD}/recipes/{name}.json", {
            "type": "minecraft:crafting_shapeless", "category": "building",
            "ingredients": [ing(i) for i in ingredients],
            "result": {"item": f"{MOD}:{result}", "count": count}})

    shapeless("shabu_wall", ["minecraft:black_concrete"] * 4 + ["minecraft:coal"], "shabu_wall", 4)
    shapeless("cherry_accent", ["minecraft:cherry_planks"] * 4 + ["minecraft:red_dye"], "cherry_accent", 4)
    shapeless("red_seat", ["minecraft:red_wool", "#minecraft:slabs"], "red_seat", 2)
    shapeless("gold_trim", ["minecraft:gold_ingot"] + ["minecraft:black_concrete"] * 4, "gold_trim", 4)
    shapeless("white_tile", ["minecraft:white_concrete"] * 4 + ["minecraft:quartz"], "white_tile", 4)
    shapeless("iron_hot_pot", ["minecraft:iron_ingot"] * 3 + ["minecraft:cauldron"], "iron_hot_pot", 1)
    w(f"{D}/{MOD}/recipes/restaurant_deed.json", {
        "type": "minecraft:crafting_shaped", "category": "misc",
        "pattern": ["WCS", "GPT", " H "],
        "key": {"W": {"item": f"{MOD}:shabu_wall"}, "C": {"item": f"{MOD}:cherry_accent"},
                "S": {"item": f"{MOD}:red_seat"}, "G": {"item": f"{MOD}:gold_trim"},
                "P": {"item": "minecraft:paper"}, "T": {"item": f"{MOD}:white_tile"},
                "H": {"item": f"{MOD}:iron_hot_pot"}},
        "result": {"item": f"{MOD}:restaurant_deed", "count": 1}})
    w(f"{D}/{MOD}/recipes/mop.json", {
        "type": "minecraft:crafting_shaped", "category": "equipment",
        "pattern": [" W ", " S ", " S "],
        "key": {"W": {"tag": "minecraft:wool"}, "S": {"item": "minecraft:stick"}},
        "result": {"item": f"{MOD}:mop", "count": 1}})
    print("data generated")


if __name__ == "__main__":
    main()
