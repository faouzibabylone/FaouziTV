package com.faouzi.tv.data

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Cache binaire compact du catalogue : bien plus rapide à relire que le JSON du fournisseur
 * (ouverture de l'app quasi instantanée sur la Fire TV).
 */
object CatalogCache {
    private const val VERSION = 3

    /** Le cache binaire est valable s'il est plus récent que le JSON d'origine. */
    fun isFresh(bin: File, json: File) = bin.exists() && (!json.exists() || bin.lastModified() >= json.lastModified())

    private fun DataOutputStream.str(s: String?) = writeUTF((s ?: "").let { if (it.length > 600) it.take(600) else it })

    fun writeVod(file: File, items: List<VodItem>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
            o.writeInt(VERSION); o.writeInt(items.size)
            for (it in items) {
                o.writeInt(it.id); o.str(it.name); o.str(it.image); o.str(it.backdrop); o.str(it.categoryId)
                o.writeDouble(it.rating); o.writeLong(it.added); o.str(it.ext); o.str(it.genre); o.str(it.plot); o.str(it.year)
            }
        }
        tmp.renameTo(file)
    }

    fun readVod(file: File, type: ContentType): List<VodItem>? = try {
        DataInputStream(BufferedInputStream(file.inputStream(), 1 shl 16)).use { i ->
            if (i.readInt() != VERSION) return null
            val n = i.readInt()
            val out = ArrayList<VodItem>(n)
            repeat(n) {
                val id = i.readInt(); val name = i.readUTF(); val image = i.readUTF().ifEmpty { null }
                val backdrop = i.readUTF().ifEmpty { null }; val cat = i.readUTF()
                val rating = i.readDouble(); val added = i.readLong(); val ext = i.readUTF()
                val genre = i.readUTF(); val plot = i.readUTF(); val year = i.readUTF()
                out += VodItem(type, id, name, image, backdrop, cat, rating, added, ext, genre, plot, year)
            }
            out
        }
    } catch (e: Exception) { null }

    fun writeLive(file: File, items: List<LiveChannel>) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        DataOutputStream(BufferedOutputStream(tmp.outputStream(), 1 shl 16)).use { o ->
            o.writeInt(VERSION); o.writeInt(items.size)
            for (it in items) {
                o.writeInt(it.id); o.writeInt(it.num); o.str(it.name); o.str(it.icon); o.str(it.categoryId); o.str(it.epgId)
            }
        }
        tmp.renameTo(file)
    }

    fun readLive(file: File): List<LiveChannel>? = try {
        DataInputStream(BufferedInputStream(file.inputStream(), 1 shl 16)).use { i ->
            if (i.readInt() != VERSION) return null
            val n = i.readInt()
            val out = ArrayList<LiveChannel>(n)
            repeat(n) {
                out += LiveChannel(i.readInt(), i.readInt(), i.readUTF(), i.readUTF().ifEmpty { null }, i.readUTF(), i.readUTF().ifEmpty { null })
            }
            out
        }
    } catch (e: Exception) { null }
}
