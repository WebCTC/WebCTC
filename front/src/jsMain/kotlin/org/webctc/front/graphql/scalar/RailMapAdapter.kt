package org.webctc.front.graphql.scalar

import com.apollographql.apollo.api.Adapter
import com.apollographql.apollo.api.AnyAdapter
import com.apollographql.apollo.api.CustomScalarAdapters
import com.apollographql.apollo.api.json.BufferedSinkJsonWriter
import com.apollographql.apollo.api.json.JsonReader
import com.apollographql.apollo.api.json.JsonWriter
import com.apollographql.apollo.api.json.jsonReader
import okio.Buffer
import org.webctc.common.types.kotlinxJson
import org.webctc.common.types.rail.IRailMapData

object RailMapAdapter : Adapter<IRailMapData> {
    override fun fromJson(reader: JsonReader, customScalarAdapters: CustomScalarAdapters): IRailMapData {
        val value = AnyAdapter.fromJson(reader, customScalarAdapters)
        val json = Buffer()
        val writer = BufferedSinkJsonWriter(json)
        AnyAdapter.toJson(writer, customScalarAdapters, value)
        writer.flush()
        return kotlinxJson.decodeFromString(json.readUtf8())
    }

    override fun toJson(writer: JsonWriter, customScalarAdapters: CustomScalarAdapters, value: IRailMapData) {
        val reader = Buffer().writeUtf8(kotlinxJson.encodeToString(value)).jsonReader()
        AnyAdapter.toJson(writer, customScalarAdapters, AnyAdapter.fromJson(reader, customScalarAdapters))
    }
}
