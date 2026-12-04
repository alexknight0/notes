package io.github.alexknight0.notes

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior

// Same documents as the website (see the header of ../../../../../../../app.js):
//   users/{uid}/notes/{id}, users/{uid}/projects/{id}, users/{uid}/ptasks/{id}, users/{uid}

data class Note(
    val id: String,
    val type: String, // task | idea | thought | fact (old "urgent" counts as task)
    val text: String,
    val createdAt: Long?,
    val updatedAt: Long?,
    val due: Long?,
    val done: Boolean,
    val images: List<String>,
    val archived: Boolean,
    val tags: List<String>,
)

data class Group(val id: String, val name: String, val color: String)

data class Project(val id: String, val name: String, val groups: List<Group>, val createdAt: Long?)

data class PTask(
    val id: String,
    val project: String,
    val group: String,
    val text: String,
    val done: Boolean,
    val doneAt: Long?,
    val createdAt: Long?,
    val summary: String?,
    val summaryOf: String?,
)

private fun Any?.ms(): Long? = (this as? Timestamp)?.toDate()?.time

fun DocumentSnapshot.toNote(): Note? {
    // ESTIMATE: a server timestamp that is still pending reads as the local time (like the website).
    val d = getData(ServerTimestampBehavior.ESTIMATE) ?: return null
    val type = (d["type"] as? String)?.let { if (it == "urgent") "task" else it } ?: return null
    val images = (d["images"] as? List<*>)?.filterIsInstance<String>()
        ?: listOfNotNull(d["image"] as? String)
    return Note(
        id = id, type = type, text = d["text"] as? String ?: "",
        createdAt = d["createdAt"].ms(), updatedAt = d["updatedAt"].ms(),
        due = d["due"].ms(), done = d["done"] as? Boolean ?: false,
        images = images, archived = d["archived"] as? Boolean ?: false,
        tags = (d["tags"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
    )
}

fun DocumentSnapshot.toProject(): Project {
    val d = getData(ServerTimestampBehavior.ESTIMATE) ?: emptyMap()
    val groups = (d["groups"] as? List<*>)?.mapNotNull { g ->
        (g as? Map<*, *>)?.let { Group(it["id"] as? String ?: return@mapNotNull null, it["name"] as? String ?: "", it["color"] as? String ?: "grey") }
    } ?: emptyList()
    return Project(id, d["name"] as? String ?: "", groups, d["createdAt"].ms())
}

fun DocumentSnapshot.toPTask(): PTask {
    val d = getData(ServerTimestampBehavior.ESTIMATE) ?: emptyMap()
    return PTask(
        id = id, project = d["project"] as? String ?: "", group = d["group"] as? String ?: "",
        text = d["text"] as? String ?: "", done = d["done"] as? Boolean ?: false,
        doneAt = d["doneAt"].ms(), createdAt = d["createdAt"].ms(),
        summary = d["summary"] as? String, summaryOf = d["summaryOf"] as? String,
    )
}
