package io.github.mianxyz.fanqiecustomizer

import android.content.Context
import java.lang.reflect.Method
import java.util.Objects
import java.util.concurrent.TimeUnit

/** Versioned reader services. Do not hold a reader Activity in the download queue. */
class ShelfBooks @Throws(Exception::class) constructor(app: Context) {
    @JvmRecord
    data class Item(val id: String, val title: String, val author: String, val cover: String)

    private val profile: BookProfile = HostSymbols.books() ?: throw NullPointerException()
    @JvmField val loader: ClassLoader = app.classLoader
    @JvmField val single: Class<*> = loader.loadClass("io.reactivex.Single")
    @JvmField val chapters: Any = singleton("com.dragon.read.reader.services.t", "a")
    @JvmField val catalog: Any = singleton("com.dragon.read.reader.services.s", "a")
    @JvmField val args: Class<*> = loader.loadClass(profile.requestType)
    @JvmField val request: Method = chapters.javaClass.getMethod(profile.requestMethod, args)

    @Throws(Exception::class)
    fun singleton(cls: String, field: String): Any =
        loader.loadClass(cls).getField(field).get(null) ?: throw IllegalStateException("missing $cls.$field")

    @Throws(Exception::class)
    fun account(): String {
        val service = loader.loadClass("com.dragon.read.component.download.base.ns.IDownloadModuleService")
        val impl = service.getField("IMPL").get(null) ?: throw IllegalStateException("missing download service")
        val user = service.getMethod("getUserId").invoke(impl) as? String
            ?: throw IllegalStateException("missing user id")
        if (user != "0" && !OfflineIndex.validId(user)) throw IllegalStateException()
        return user
    }

    @Throws(Exception::class)
    fun await(source: Any?): Any? {
        if (source == null) throw IllegalStateException("null single source")
        val bounded = single.getMethod("timeout", Long::class.javaPrimitiveType!!, TimeUnit::class.java)
            .invoke(source, 20L, TimeUnit.SECONDS)
        return single.getMethod("blockingGet").invoke(bounded)
    }

    @Throws(Exception::class)
    fun shelf(): List<*> {
        val service = loader.loadClass("com.dragon.read.component.biz.api.NsBookshelfApi")
        val impl = service.getField("IMPL").get(null) ?: throw IllegalStateException("missing shelf service")
        return service.getMethod("getBookshelfDataList").invoke(impl) as? List<*>
            ?: throw IllegalStateException("missing shelf list")
    }

    @Throws(Exception::class)
    fun directory(item: Item): OfflineIndex.Book {
        val cache = catalog.javaClass.getMethod("h", String::class.java).invoke(catalog, item.id)
        var chapters: Collection<*> = (if (cache == null) null else get(cache, "getChapterItemList") as? Map<*, *>)?.values
            ?: emptyList<Any>()
        if (chapters.isEmpty()) {
            chapters = await(catalog.javaClass.getMethod("l", String::class.java).invoke(catalog, item.id)) as? List<*>
                ?: throw IllegalStateException("missing chapter list")
        }
        val entries = ArrayList<OfflineIndex.Entry>()
        var rowClass: Class<*>? = null
        var idMethod: Method? = null
        var nameMethod: Method? = null
        for (row in chapters) {
            if (row == null) continue
            if (row.javaClass !== rowClass) {
                rowClass = row.javaClass
                idMethod = rowClass.getMethod("getChapterId")
                nameMethod = rowClass.getMethod("getChapterName")
            }
            val id = Objects.toString(idMethod!!.invoke(row), "")
            if (!OfflineIndex.validId(id)) throw IllegalArgumentException()
            entries.add(OfflineIndex.Entry(id, Objects.toString(nameMethod!!.invoke(row), "")))
        }
        if (entries.isEmpty()) throw IllegalStateException()
        return OfflineIndex.Book(item.id, item.title, item.author, entries)
    }

    @Throws(Exception::class)
    fun chapter(book: String, e: OfflineIndex.Entry): String {
        val param = args.getConstructor().newInstance()
        args.getField("a").set(param, book)
        args.getField("b").set(param, e.id)
        val info = await(request.invoke(chapters, param)) ?: throw IllegalStateException("missing chapter info")
        val t = info.javaClass
        if (book != t.getField("bookId").get(info) || e.id != t.getField("chapterId").get(info)) {
            throw IllegalStateException()
        }
        return t.getField("content").get(info) as? String ?: throw IllegalStateException("missing chapter content")
    }

    @Throws(Exception::class)
    fun books(): Map<String, Item> {
        val items = LinkedHashMap<String, Item>()
        var itemClass: Class<*>? = null
        var typeMethod: Method? = null
        var idMethod: Method? = null
        var flagField: java.lang.reflect.Field? = null
        var titleField: java.lang.reflect.Field? = null
        var authorField: java.lang.reflect.Field? = null
        var coverField: java.lang.reflect.Field? = null
        for (row in shelf()) {
            if (row == null) continue
            val cls = row.javaClass
            if (cls.name != profile.shelfItem) continue
            if (cls !== itemClass) {
                itemClass = cls
                typeMethod = cls.getMethod("getBookType")
                idMethod = cls.getMethod("getBookId")
                flagField = cls.getField("M")
                titleField = cls.getField("e")
                authorField = cls.getField("a")
                coverField = cls.getField("g")
            }
            if (typeMethod!!.invoke(row)?.toString() != "READ" || flagField!!.getBoolean(row)) continue
            val id = Objects.toString(idMethod!!.invoke(row), "")
            if (!OfflineIndex.validId(id)) continue
            val title = Objects.toString(titleField!!.get(row), "")
            if (title.trim().isNotEmpty()) {
                items[id] = Item(
                    id, title,
                    Objects.toString(authorField!!.get(row), ""),
                    Objects.toString(coverField!!.get(row), "")
                )
            }
        }
        return items
    }

    companion object {
        @JvmStatic
        @Throws(Exception::class)
        fun get(o: Any, method: String): Any? = o.javaClass.getMethod(method).invoke(o)

        @JvmStatic
        @Throws(Exception::class)
        fun text(o: Any, method: String): String = Objects.toString(get(o, method), "")
    }
}
