package dev.oganesson.intelligence

import java.util.Locale

/** Stable component IDs, never labels, are used for the user's home layout. */
object HomeAppOrder {
    const val MAX_PINNED=12
    fun resolve(stored:List<String>?,available:List<String>):List<String>{
        val valid=available.toSet()
        return (stored?:available.take(8)).distinct().filter{it in valid}.take(MAX_PINNED)
    }
    fun toggle(stored:List<String>,id:String):List<String> =
        if(id in stored)stored.filterNot{it==id}
        else if(stored.size<MAX_PINNED)stored+id else stored
    fun matches(label:String,packageName:String,query:String):Boolean{
        val q=query.trim().lowercase(Locale.ROOT)
        return q.isEmpty()||label.lowercase(Locale.ROOT).contains(q)||packageName.lowercase(Locale.ROOT).contains(q)
    }
}
