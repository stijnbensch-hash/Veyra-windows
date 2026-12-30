package com.veyra.windows.data.shelves

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Houdt de eigen planken en mappen bij voor de hele app (Apple: `UserShelfStore`/`UserShelfViewModel`,
 * Google TV: `UserShelvesViewModel`). Elke wijziging gaat meteen naar `shelves.json`; een
 * bewerking die een grens van [UserShelfLogic] breekt, verandert niets en zet [message].
 */
class ShelvesController(
    val store: UserShelfStore = UserShelfStore(),
) {
    var shelves by mutableStateOf(store.load())
        private set
    var message by mutableStateOf<String?>(null)
        private set

    fun clearMessage() {
        message = null
    }

    fun reload() {
        shelves = store.load()
    }

    private fun act(block: () -> List<UserShelf>): Boolean = try {
        val next = block()
        shelves = next
        store.save(next)
        message = null
        true
    } catch (error: IllegalArgumentException) {
        message = error.message ?: "Dat lukte niet."
        false
    } catch (error: IllegalStateException) {
        message = error.message ?: "Dat lukte niet."
        false
    }

    fun addShelf(title: String, source: ShelfSource, parentId: String? = null, image: String? = null): Boolean =
        act {
            UserShelfLogic.add(
                shelves,
                UserShelf(
                    title = UserShelfLogic.cleanTitle(title),
                    source = source,
                    image = UserShelfLogic.cleanImage(image),
                ),
                parentId,
            )
        }

    /** Een nieuwe map; [children] maakt in één keer een kant-en-klare map (bibliotheek). */
    fun addFolder(title: String, parentId: String? = null, children: List<UserShelf> = emptyList()): Boolean = act {
        val folder = UserShelfLogic.add(
            shelves,
            UserShelf(
                title = UserShelfLogic.cleanTitle(title),
                source = ShelfSource.Folder,
                children = children,
                expand = if (children.isEmpty()) null else true,
            ),
            parentId,
        )
        folder
    }

    fun addCuratedCategory(categoryId: String, parentId: String? = null): Boolean {
        val category = VeyraCuratedCatalog.category(categoryId) ?: return false
        return act { UserShelfLogic.add(shelves, category.makeFolder(), parentId) }
    }

    fun addCuratedShelf(shelfId: String, parentId: String? = null): Boolean {
        val shelf = VeyraCuratedCatalog.categories().flatMap { it.shelves }.firstOrNull { it.id == shelfId } ?: return false
        return act { UserShelfLogic.add(shelves, shelf.makeShelf(), parentId) }
    }

    fun rename(id: String, title: String): Boolean =
        act { UserShelfLogic.update(shelves, id) { it.copy(title = UserShelfLogic.cleanTitle(title)) } }

    fun setEnabled(id: String, enabled: Boolean): Boolean =
        act { UserShelfLogic.update(shelves, id) { it.copy(enabled = enabled) } }

    fun setExpanded(id: String, expanded: Boolean): Boolean =
        act { UserShelfLogic.update(shelves, id) { it.copy(expand = expanded) } }

    fun setImage(id: String, image: String?): Boolean =
        act { UserShelfLogic.update(shelves, id) { it.copy(image = UserShelfLogic.cleanImage(image)) } }

    fun remove(id: String): Boolean = act { UserShelfLogic.remove(shelves, id) }

    fun move(id: String, delta: Int): Boolean = act { UserShelfLogic.move(shelves, id, delta) }

    fun moveInto(id: String, folderId: String?): Boolean = try {
        val next = UserShelfLogic.moveInto(shelves, id, folderId)
        shelves = next
        store.save(next)
        message = null
        true
    } catch (error: IllegalArgumentException) {
        message = error.message ?: "Dat lukte niet."
        false
    }

    fun replaceAll(next: List<UserShelf>): Boolean = act { next.take(UserShelfLogic.MAX_TOTAL) }
}
