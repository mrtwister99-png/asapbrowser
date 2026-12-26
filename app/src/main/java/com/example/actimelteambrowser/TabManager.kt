package com.example.actimelteambrowser

/**
 * Složka v přehledu karet: skupina karet (jejich id) s barvou. V přehledu se ukáže jako jedna dlaždice
 * na místě své první karty. Složka s méně než 2 kartami zaniká (viz TabManager.prune).
 */
class TabGroup(
    val id: Long, val members: MutableList<Long>, var color: Int = 0xFFCDA24D.toInt(), var name: String = "",
    var keep: Boolean = false,   // skupina zalozena tlacitkem "+ Nova skupina": zustava i prazdna / s jednou kartou
    var incognito: Boolean = false   // slozka anonymnich karet s keep: neuklada se a prazdna zanika
)

/**
 * Čistá logika složek a pořadí karet: žádný Android, žádný WebView, jen id karet.
 * Samotné karty (BrowserTab s WebView) zůstávají v BrowserTabs a v MainActivity; TabManager pracuje s jejich id
 * a s obecným seznamem karet (T + funkce idOf), takže se dá zkoušet i s obyčejnými čísly.
 *
 * Id dlaždice v přehledu: kladné = karta, záporné = složka (-id složky).
 */
class TabManager {
    val groups = ArrayList<TabGroup>()
    private var nextGroupId = 1L

    fun groupOf(tabId: Long): TabGroup? = groups.firstOrNull { tabId in it.members }

    /** Složka podle id dlaždice z přehledu (záporné číslo). */
    fun groupByTile(tileId: Long): TabGroup? = groups.firstOrNull { it.id == -tileId }

    /** Nová složka z daných karet (volající zajistí, že karty ještě v žádné složce nejsou). */
    fun newGroup(members: MutableList<Long>): TabGroup {
        val g = TabGroup(nextGroupId++, members)
        groups.add(g)
        return g
    }

    fun clear() = groups.clear()

    /** Odebere zaniklé karty a zruší složky, které mají méně než 2 karty (anonymní s keep až prázdné). */
    fun prune(aliveIds: Set<Long>) {
        for (g in groups) g.members.retainAll(aliveIds)
        groups.removeAll { it.members.size < 2 && (!it.keep || (it.incognito && it.members.isEmpty())) }
    }

    /** Vyjme karty ze všech složek (složky s méně než 2 kartami je pak potřeba zrušit přes prune). */
    fun removeFromGroups(ids: Collection<Long>) {
        val set = ids.toSet()
        for (g in groups) g.members.removeAll(set)
    }

    /** Záporná id (složky) rozbalí na id jejich karet; kladná nechá. */
    fun expandIds(ids: List<Long>): Set<Long> {
        val all = HashSet<Long>()
        for (id in ids) {
            if (id < 0) groupByTile(id)?.let { all.addAll(it.members) } else all.add(id)
        }
        return all
    }

    /** Položky přehledu v pořadí karet: jedna karta, nebo složka (na místě své první karty). */
    fun <T> buildItems(modeTabs: List<T>, idOf: (T) -> Long): MutableList<Pair<TabGroup?, List<T>>> {
        val items = ArrayList<Pair<TabGroup?, List<T>>>()
        val seen = HashSet<Long>()
        for (t in modeTabs) {
            val id = idOf(t)
            if (id in seen) continue
            val g = groupOf(id)
            if (g == null) {
                items.add(Pair(null, listOf(t)))
                seen.add(id)
            } else {
                val ms = g.members.mapNotNull { mid -> modeTabs.firstOrNull { idOf(it) == mid } }
                items.add(Pair(g, ms))
                for (x in ms) seen.add(idOf(x))
            }
        }
        return items
    }

    /** Nové pořadí karet po přesunu dlaždice fromId na místo dlaždice toId; null = nic se nemění. */
    fun <T> reorderedFlat(modeTabs: List<T>, idOf: (T) -> Long, fromId: Long, toId: Long): List<T>? {
        val items = buildItems(modeTabs, idOf)
        fun idx(id: Long) = items.indexOfFirst { (g, ms) -> if (id < 0) g?.id == -id else g == null && idOf(ms[0]) == id }
        val from = idx(fromId)
        val to = idx(toId)
        if (from < 0 || to < 0 || from == to) return null
        val moved = items.removeAt(from)
        items.add(to, moved)
        return items.flatMap { it.second }
    }

    /** Přesun karty uvnitř složky; true = pořadí se změnilo. */
    fun moveInGroup(groupTileId: Long, fromId: Long, toId: Long): Boolean {
        val g = groupByTile(groupTileId) ?: return false
        val from = g.members.indexOf(fromId)
        val to = g.members.indexOf(toId)
        if (from < 0 || to < 0 || from == to) return false
        g.members.add(to, g.members.removeAt(from))
        return true
    }

    /** Id karet výběru v daném pořadí (složky rozbalené), bez opakování; složka skipTileId se přeskočí. */
    fun selectedTabs(ids: List<Long>, skipTileId: Long? = null): List<Long> {
        val out = LinkedHashSet<Long>()
        for (id in ids) {
            if (id == skipTileId) continue
            if (id < 0) groupByTile(id)?.let { out.addAll(it.members) } else out.add(id)
        }
        return out.toList()
    }

    /**
     * Přesune karty i celé složky (záporná id) do existující složky. Zdrojové složky zaniknou (i s keep a prázdné),
     * cíl si nechá název, barvu i keep. False = nebylo co přesunout.
     */
    fun moveToGroup(ids: List<Long>, targetTileId: Long): Boolean {
        val target = groupByTile(targetTileId) ?: return false
        val sources = ids.filter { it < 0 && it != targetTileId }.mapNotNull { groupByTile(it) }
        val moving = selectedTabs(ids, targetTileId).filter { it !in target.members }
        if (moving.isEmpty() && sources.isEmpty()) return false
        groups.removeAll(sources.toSet())
        removeFromGroups(moving)
        target.members.addAll(moving)
        return true
    }

    /**
     * Nová složka z vybraných karet a složek. S jednou kartou dostane keep, aby ji prune nezrušil.
     * Null = výběr neobsahuje žádnou kartu.
     */
    fun moveToNewGroup(ids: List<Long>, incognito: Boolean = false): TabGroup? {
        val moving = selectedTabs(ids)
        if (moving.isEmpty()) return null
        val sources = ids.filter { it < 0 }.mapNotNull { groupByTile(it) }
        // v poradi skupin zustane na miste prvni vybrane slozky
        val at = sources.minOfOrNull { groups.indexOf(it) }
        groups.removeAll(sources.toSet())
        removeFromGroups(moving)
        val g = newGroup(moving.toMutableList())
        g.keep = moving.size < 2
        g.incognito = incognito
        if (at != null) {
            groups.remove(g)
            groups.add(at.coerceAtMost(groups.size), g)
        }
        return g
    }

    /**
     * Pořadí karet po přesunu do složky: karty block (v tomto pořadí) půjdou za poslední kartu z anchor,
     * a když tam žádná není, na místo první přesouvané.
     */
    fun <T> placedTogether(modeTabs: List<T>, idOf: (T) -> Long, block: List<Long>, anchor: Collection<Long>): List<T> {
        val set = block.toSet()
        val byId = modeTabs.associateBy(idOf)
        val rest = modeTabs.filter { idOf(it) !in set }.toMutableList()
        var at = rest.indexOfLast { idOf(it) in anchor } + 1
        if (at == 0) {
            val first = modeTabs.indexOfFirst { idOf(it) in set }
            at = if (first < 0) rest.size else first   // pred prvni presouvanou zadna presouvana neni
        }
        rest.addAll(at, block.mapNotNull { byId[it] })
        return rest
    }

    /** Přeřadí složku na místo jiné v pořadí skupin (záložka Skupiny, i prázdné složky). */
    fun moveGroup(fromTileId: Long, toTileId: Long): Boolean {
        val from = groups.indexOfFirst { it.id == -fromTileId }
        val to = groups.indexOfFirst { it.id == -toTileId }
        if (from < 0 || to < 0 || from == to) return false
        groups.add(to, groups.removeAt(from))
        return true
    }

    /** Pořadí skupin srovná podle pořadí karet; skupiny bez karet z modeTabs zůstanou na svém místě. */
    fun <T> syncGroupOrder(modeTabs: List<T>, idOf: (T) -> Long) {
        val ordered = buildItems(modeTabs, idOf).mapNotNull { it.first }
        val present = ordered.toSet()
        val slots = groups.indices.filter { groups[it] in present }
        for ((k, p) in slots.withIndex()) groups[p] = ordered[k]
    }

    /** Pořadí karet podle pořadí skupin: složky si vymění místa, samostatné karty zůstanou kde jsou. */
    fun <T> flatInGroupOrder(modeTabs: List<T>, idOf: (T) -> Long): List<T> {
        val items = buildItems(modeTabs, idOf)
        val folders = items.filter { it.first != null }.sortedBy { groups.indexOf(it.first) }.iterator()
        return items.flatMap { if (it.first == null) it.second else folders.next().second }
    }

    /**
     * Přetažení karty dragId na kartu (kladné id) nebo složku (záporné id) targetId.
     * Vrací členy výsledné složky, nebo null, když se nic nestalo.
     */
    fun merge(dragId: Long, targetId: Long): MutableList<Long>? {
        if (dragId < 0 || dragId == targetId) return null
        if (groupOf(dragId) != null) return null
        return if (targetId < 0) {
            val g = groupByTile(targetId) ?: return null
            g.members.add(dragId)
            g.members
        } else {
            if (groupOf(targetId) != null) return null
            newGroup(mutableListOf(targetId, dragId)).members
        }
    }
}
