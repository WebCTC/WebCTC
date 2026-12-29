package org.webctc.adapter.minecraft.storage

import com.webauthn4j.authenticator.AuthenticatorImpl
import com.webauthn4j.data.attestation.authenticator.AAGUID
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData
import com.webauthn4j.data.attestation.authenticator.EC2COSEKey
import com.webauthn4j.data.attestation.statement.NoneAttestationStatement
import io.kotest.core.spec.style.FunSpec
import java.security.KeyPairGenerator
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlin.uuid.Uuid
import io.kotest.matchers.shouldBe
import net.minecraft.nbt.NBTTagCompound
import org.webctc.common.types.PosInt
import org.webctc.common.types.rail.LargeRailData
import org.webctc.common.types.railgroup.RailGroup
import org.webctc.common.types.railgroup.RailGroupFolder
import org.webctc.railgroup.RailGroupData
import org.webctc.common.types.tecon.TeCon
import org.webctc.common.types.tecon.shape.Signal

class SavedDataCompatibilityTest : FunSpec({
    test("rail cache still round-trips through position NBT and the existing JSON key") {
        val pos = PosInt(10, 64, -7)
        val rail = LargeRailData(pos, true, emptyList())
        val cache = RailCacheData("test-rail-cache")
        val nbt = NBTTagCompound()
        cache.replace(mapOf(pos to rail))
        cache.writeToNBT(nbt)
        val tag = nbt.getTagList("RailCache", 10).getCompoundTagAt(0)
        tag.getCompoundTag("pos").getInteger("z") shouldBe -7
        tag.hasKey("json") shouldBe true
        val reloaded = RailCacheData("test-rail-cache-reloaded")
        reloaded.readFromNBT(nbt)
        reloaded.snapshot() shouldBe mapOf(pos to rail)
    }

    test("TeCon saved data keeps its data compound and polymorphic parts") {
        val panel = TeCon(name = "Existing panel", parts = listOf(Signal(signalPos = PosInt(10, 64, -7))))
        val cache = TeConData("test-tecon")
        val nbt = NBTTagCompound()
        cache.definitions.add(panel)
        cache.writeToNBT(nbt)
        val tag = nbt.getTagList("teConList", 10).getCompoundTagAt(0)
        tag.getString("uuid") shouldBe panel.uuid.toString()
        tag.getCompoundTag("data").getTagList("parts", 8).tagCount() shouldBe 1

        val reloaded = TeConData("test-tecon-reloaded")
        reloaded.readFromNBT(nbt)
        reloaded.definitions.find(panel.uuid) shouldBe panel
    }

    test("credentials return detached authenticators and retain their saved NBT representation") {
        val uuid = Uuid.random()
        val key = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
            .generateKeyPair().public as ECPublicKey
        val credentialId = byteArrayOf(1, 2, 3)
        val credential = AttestedCredentialData(AAGUID.ZERO, credentialId, EC2COSEKey.create(key))
        val data = CredentialData("credentials-test")
        val store = data.store(Dispatchers.Unconfined)
        store.register(uuid, AuthenticatorImpl(credential, NoneAttestationStatement(), 0))
        data.isDirty shouldBe true
        data.setDirty(false)

        val detached = requireNotNull(store.find(uuid, credentialId))
        detached.counter = 5
        store.find(uuid, credentialId)?.counter shouldBe 0
        store.recordAuthentication(uuid, credentialId, detached.counter)
        store.find(uuid, credentialId)?.counter shouldBe 5
        data.isDirty shouldBe true

        val nbt = NBTTagCompound()
        data.writeToNBT(nbt)
        val player = nbt.getTagList("CredentialData", 10).getCompoundTagAt(0)
        player.getString("uuid") shouldBe uuid.toString()
        player.getTagList("credentials", 10).getCompoundTagAt(0).getLong("signCount") shouldBe 1
        val reloaded = CredentialData("credentials-reloaded")
        reloaded.readFromNBT(nbt)
        reloaded.store(Dispatchers.Unconfined).find(uuid, credentialId)?.counter shouldBe 1
    }

    test("the retained RailGroupData class uses the existing group and folder NBT tags") {
        val folder = RailGroupFolder(name = "Station")
        val rail = PosInt(3, 64, 8)
        val group = RailGroup(name = "Track 1", railPosList = setOf(rail), folderUuid = folder.uuid)
        val cache = RailGroupData("test-groups")
        val nbt = NBTTagCompound()
        cache.definitions.add(group)
        cache.definitions.add(folder)
        cache.writeToNBT(nbt)
        nbt.getTagList("RailGroupData", 10).getCompoundTagAt(0).getString("folderUuid") shouldBe folder.uuid.toString()
        nbt.getTagList("RailGroupFolderData", 10).getCompoundTagAt(0).getString("name") shouldBe "Station"

        val reloaded = RailGroupData("test-groups-reloaded")
        reloaded.readFromNBT(nbt)
        val loaded = reloaded.definitions.groups().single()
        loaded.name shouldBe "Track 1"
        loaded.railPosList shouldBe setOf(rail)
        loaded.folderUuid shouldBe folder.uuid
        reloaded.definitions.folders().single().name shouldBe "Station"
    }
})
