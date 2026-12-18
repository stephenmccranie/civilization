# Ownership and trade

A Hearth protects a bounded place by burning Coal; Trade Counters exchange any two physical item types; the Survey Table maps claims and offers. Each claim has one owner, who shares access through a per-claim username whitelist. All three controllers are Assembly Bench jobs (ten seconds of hand work) and face the player when placed.

## Hearth

The Hearth is a claim's fire, built up in three stages. Assemble its controller, the forged fire basket, from **4 stone bricks, 4 Coal and 1 iron block** and place it; its construction guide shows the first stage. Right-click the hearth or any part of it with a stage's materials to build it, as with any [modelled machine](machines.md); only the first unfinished stage can be built, and the guide shows that stage alone.

| Stage | Sections | Ground | Upkeep per real hour |
| --- | --- | --- | --- |
| I, a fieldstone hearth | Hearth (8 stone), Shoulder and chimney (6 stone), Coal bay (6 planks) | 64×64 | 1 Coal (250 MJ) |
| II, a brick stack | Brick cheeks (8 bricks), Brick shoulders (4), Brick stack (6), Fire front (4 iron ingots), Second coal bay (6 planks) | 128×128 | 4 Coal (1 GJ) |
| III, a great hearth | Apron (6 stone bricks), Surround (8), High stack (8 bricks), Cornice (4 stone bricks), Coal bunker (8 stone bricks) | 256×256 | 16 Coal (4 GJ) |

Stone sections take stone, cobblestone or cobbled deepslate; dressed ones take stone bricks, smooth stone or chiseled stone bricks; bays take any planks. Every tier covers **64 blocks vertically**, from the hearth's Y−32 through Y+31, and is centered horizontally with the half-open convention (tier I spans −32 through +31 on X and Z). A hearth whose first stage is unfinished holds no ground and cannot be lit.

**Feeding.** Right-click the hearth or any part of it with Coal in hand: its bays take the held stack, up to **864 Coal**. The owner and whitelist feed a burning hearth. Anyone may light a cold one whose ground overlaps no burning claim, which makes them its owner, clears its whitelist and closes any sale. While the claim has Coal the fire burns: flames lick its basket, it lights the ground around it, crackles and spits embers, and smoke rises from the chimney's top; flames and smoke grow at each tier, and the smoke is seen as far as the hearth is loaded. The bays and bunker hold the reserve as a heap of Coal in eight levels, heaped above the rim when full, and the burn warms the masonry and the air around it at [13,000 heat units per Coal](heat.md#sources).

**Rising and stepping down.** The claim follows the hearth's whole stages each second while the hearth is loaded. A hearth holding Coal rises once its next stage stands and it can warm the new masonry: **24 hours of the new tier's upkeep — 24, 96 or 384 Coal** — from the reserve. A rise that would empty the reserve, or reach over a burning neighbour's ground, waits and the menu says why; it completes once more Coal is fed or the neighbour lapses. A cold hearth rises without a warm-up. Taking a stage apart steps the claim down at once and costs no Coal: breaking any part removes the outermost section built there, returning what was paid for it once. A rebuilt stage warms again. There is no cooldown.

Upkeep uses real elapsed time, including logout, unloaded chunks and server downtime. The partly burned Coal cannot be taken but counts toward remaining protection. **At zero reserve protection ends immediately**, with no grace period, and the hearth stands cold for anyone to light.

New ground starts protecting **ten real minutes** after it is claimed: the whole claim after a cold hearth is lit, and the added ring after it rises. Ground the claim already protected stays protected throughout. Until then the menu reads **Kindling** or **Rising** with the minutes left.

Protected land lets its owner and whitelist build, break and use facilities; others can walk through and use public trade menus and the hearth's menu. Unclaimed buildings stay usable and breakable. Level-2 operators bypass land protection for administration, but stock and hearth management still enforce access.

Breaking the hearth's controller returns every section's materials, ends its claim and drops its whole remaining Coal; the partly burned piece is not refunded.

**Menu.** Right-click the hearth with an empty hand for its menu, in the cabinet interface and with no Coal slots: the fire and the reserve gauge above the inventory, a header above them, and on the right the actions this player has. The header shows everyone at the hearth its state (**Burning**, **Kindling** or **Rising**, **Sold** with the hours to handover, **Cold** or **Unbuilt**), its tier, size and owner, the reserve, the burn per hour and the time left, and a waiting rise or an open sale with its price. The owner alone sees **Whitelist**, **Sale**, **Take Coal** and **Collect**; the whitelist sees **Take Coal**; anyone else sees **Buy** while the claim is open to sale; anyone owed Coal there sees **Collect**. Take Coal hands over one stack of whole Coal. The server checks permission on every action.

## Safe zones and the frontier

A protecting claim is a **safe zone** for everyone inside it, owner, whitelist and visitors alike: no player there can hurt another, by blade, arrow or bullet. Everywhere else is **frontier**, where any player can hurt any other. A hit lands only when attacker and victim both count as on the frontier, so nothing lands into or out of a claim. The server's `pvp` setting and team friendly-fire rules do not decide this.

Hurting another player **marks** the attacker for five real minutes, restarted by each hit that takes health. A marked player counts as on the frontier wherever they stand, and anyone can hit them from anywhere, including from inside a claim; they can themselves hurt only players who count as on the frontier. Hitting a marked player marks the attacker like any other hit, so fighting back marks the victim too. The mark survives logging out. Opponents in a live [Gladiator Pit](gladiator-pit.md) match fight under the pit's rules and are never marked.

**Logging out** on the frontier leaves the player's body standing in the world for **30 seconds**, or until their mark ends if that is later; a marked player's body also stays, until the mark ends, inside a safe zone. An unmarked player in a safe zone leaves at once. A lost connection, a timeout and a kick all count as logging out. The body is still the player: it falls, is pushed, hurt and killed like anyone, and a kill leaves its [loot bag](survival.md#death-and-the-loot-bag) and marks the killer. Logging back in takes the body over where it stands, wounds and all; the owner of a killed body comes back to the respawn screen. Until the body goes the player counts as online and stays in the player list, and the leave message appears when it goes. A player enrolled at a Gladiator Pit leaves at once under the pit's rules. A server restart ends every body where it stands, with everything it carried.

The action bar says **Safe zone**, **Frontier** or **Marked** when a player's standing changes, and tells an attacker whose hit was refused which of the two is in a safe zone.

Only harm attributed to a player follows this rule: a tamed wolf or placed lava still hurts inside a safe zone. Explosions hurt nobody inside a protecting claim, marked or not.

## Takeover

Land changes hands only by a takeover. The owner opens the claim to sale with **Sale** at the hearth and can close it again until someone buys. While it is open anyone may buy it at **five times the stake a siege of it requires**: its stored Coal, and at least a week of its upkeep, so at least 840, 3,360 or 13,440 Coal by tier. **Buy** names the price; pressing it again within ten seconds pays it, if it still stands, **drawn whole from the buyer's pockets, Hand, worn pack and the stores in the Nearby panel**, or not at all. Payment is held at the hearth, not given to the seller. [Sieges](../design_direction.md#conflict), which will also open a takeover, are not built yet.

The seller then has exactly **48 hours** to move out, and may remove buildings, machines, goods and the hearth itself. The land record and locked energy stay anchored at the hearth's position: place a hearth there again, or stand within six blocks and use `/civilization land` to collect what is owed. Sellers are notified when online, and login notices list pending handovers and collectible payments.

- Upkeep continues; the owner, whitelisted players and the buyer can feed the hearth without repricing. Taking Coal, rising, stepping down and the sale switch are locked.
- At the deadline, ownership and the remaining reserve pass to the buyer, the whitelist is cleared, the sale closes and the payment becomes collectible by the seller at the hearth.
- If energy reaches zero before or at handover, protection ends, the takeover is canceled and the **full payment becomes collectible by the buyer**; the seller gets nothing.

Payments and refunds are reserved Coal held at that location, collected through the hearth's **Collect** or a nearby `/civilization land`, in stack-sized portions into free inventory space. There are no remote balances. Removing the block erases nothing owed, and breaking a hearth during a pending takeover keeps its claim and Coal. Deadlines settle in order even if the area stayed unloaded.

## Claim whitelist

There are no groups. The owner opens **Whitelist** at the hearth, types a username and selects **Add** or **Remove**; listed names can be selected for removal. Only the owner sees the list. Players must have joined the server before. Access is stored by UUID, so name changes keep it. Each claim has its own list of up to 128 entries.

Whitelisted players fully use the claim: building, storage, machines, feeding the hearth and taking its Coal, building and taking apart its stages, and managing the owner's trade counters inside it, subject to takeover locks. Only the owner edits the whitelist, opens the sale or collects sale payments. Removal applies to already-open inventories. Counters outside a matching owner's active claim stay personally managed.

## Trade Counter

Assemble it from **6 planks, 2 Iron Plates and 1 chest**. It is an oak exchange cabinet with a balance-scale emblem and a counting tray. Each counter holds **one item-for-item offer** and **one shared 27-slot chest inventory** of any normal items within their stack limits.

1. Pick up an item on the cursor and click the left **Receive** selector to set a ghost copy; the carried item is not consumed.
2. Set the right **Pay** selector the same way (default Coal; any item works).
3. Type the **Per trade** quantities (1–9999, possibly several stacks; both sides must fit their inventories) and press Enter, click away or close to save.
4. Put payment stock in the chest; incoming goods arrive there too.
5. Customers see **You give** and **You get**; each **Trade** click exchanges exactly one complete batch.

Clicking a selector with an empty cursor clears it. Ghosts cannot be extracted, cloned or spent, and changing an offer leaves stored items alone. Item components must match exactly, durability included. To sell bread for Coal, set Receive to Coal and Pay to bread.

Only the owner and authorized whitelist can edit offers or move stock; customers can see stock but not take it, and access is rechecked on every operation. Offers run while the owner is offline. Both inventories must hold the items and room; outgoing items can free space for incoming ones, nothing commits unless both sides validate, incoming goods cannot fund the same trade, and competing customers cannot spend the same last payment. A stale offer revision refreshes without trading. Chests and hoppers cannot attach.

Breaking the counter drops its goods and Coal. Its owner gets no land claim from it: outside protected land anyone can break it, and a land buyer can remove a left-behind counter and recover its contents.

## Survey Table

A **2×2, one-high** table: assemble **Survey Table Sections** from 1 paper, 1 oak slab and 1 Copper Plate, then craft one section with a compass into the **Survey Table Controller**. Place the controller and three more sections following its construction guide; each piece is placed and recovered independently. Removing any section disables the table.

The oak-and-copper tabletop (using the resource pack's wood and copper) shows one continuous north-up map of **256×256 world blocks** centered on the controller. Right-click any section for a closer view; leaving eight blocks or losing a section closes it, and claim access is rechecked throughout. There is no handheld map, hotkey, panning or minimap.

- **Gold outlines:** powered claims; select one for owner, size, hearth coordinates and inclusive vertical bounds. Exhausted claims disappear and pending handovers are labeled.
- **Blue markers:** placed Trade Counters, configured or not; select one for You give / You get quantities and stocked payments (information, not a reservation).
- **White marker:** the table center, or your position in the closer view. No other players, cargo or private deposits are shown.
- Toggle claim and counter layers in the closer view; click repeatedly to cycle overlapping markers.

Terrain is **surveyed automatically** and shared by everyone at the table, saved in its block entity: 4×4-block samples, at most 64 per tick while a player is within 24 blocks (a full pass takes about 3.2 seconds), from already-loaded surface chunks only. Unavailable samples keep their previous color or parchment. Ceiling dimensions have no survey. A new table surveys afresh. The tabletop syncs terrain and markers every five seconds while attended and the closer view every two seconds; views are dimension-local and capped at 256 markers, and the client caches at most 32 tables.

## Protection scope

Protection covers ordinary block breaking and placement, block interactions and tool use, buckets, crop trampling, entity interaction (a [loot bag](survival.md#death-and-the-loot-bag) follows its own rule instead) and player-attributed damage to animals, mobs and other creatures, explosions, fire spread and destruction, common mob griefing, pistons across ownership boundaries, and vanilla hopper, dispenser, dropper and fluid movement across boundaries. Automation inside one claim is allowed; crossing a boundary needs matching owners at both ends or both ends unclaimed. Chest, hopper and machine menus, and those of chest boats and chest and hopper minecarts, recheck access on every click, including after whitelist removal or handover; a pack animal's chest is not rechecked once it is open. These are targeted integrations, not a guarantee against arbitrary mods or administrative world edits.

`civilization_civic` saved data in the Overworld owns identities, whitelists, tiers, reserves, held payments and proceeds for all dimensions, so removing a hearth cannot remove a pending transaction; the hearth's block entity owns only its built sections and what was paid for them. Claim lookups use a chunk index; upkeep settles once per second for active claims and at action time, without loading chunks. A claim's tier follows its hearth only while the hearth is loaded. Mutations run on the server thread. Normal saves are safe; a crash between Minecraft's separate world and player saves is not transactional.

## Save compatibility

- The Survey Table Controller keeps the item ID `civilization:survey_map`; old survey map items are controllers. Old per-player survey files are ignored, not deleted.
- Land controller claims load as unbuilt hearths holding no ground; the land controller block is gone.
- Legacy group ownership loads as personal ownership by the former leader, with former members copied to each claim's whitelist.
- Legacy buy/sell counter offers load as the matching Receive/Pay pair with goods moved into the chest; Coal that does not fit stays collectible by the owner through `/civilization land` within six blocks.
