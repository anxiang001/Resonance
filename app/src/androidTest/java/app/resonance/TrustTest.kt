package app.resonance

import android.content.pm.PackageManager
import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.*
import java.security.spec.ECGenParameterSpec
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TrustTest {
    @Test fun encryptedBackup() {
        val data="共鸣 · test".toByteArray()
        val pass=java.util.UUID.randomUUID().toString()
        val blob=Archive.crypt(data,pass,true)
        assertArrayEquals(data,Archive.crypt(blob,pass,false))
        blob[33]=(blob[33].toInt() xor 1).toByte()
        assertTrue(runCatching {Archive.crypt(blob,pass,false)}.isFailure)
    }
    @Test fun signatureAndApk() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val pair=KeyPairGenerator.getInstance("EC").apply {initialize(ECGenParameterSpec("secp256r1"))}.generateKeyPair()
        val file=File(ctx.applicationInfo.sourceDir)
        val sha=MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input->
            val buf=ByteArray(65536)
            while(true){val n=input.read(buf);if(n<0)break;sha.update(buf,0,n)}
        }
        val cert=ctx.packageManager.getPackageInfo(ctx.packageName,PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo!!.apkContentsSigners.single().toByteArray()
        val raw=JSONObject().put("package",ctx.packageName).put("version",BuildConfig.VERSION_NAME)
            .put("code",BuildConfig.VERSION_CODE).put("minCode",0).put("minSdk",29).put("notes","instrumentation")
            .put("sha256",sha.digest().joinToString(""){"%02x".format(it)}).put("certificate",digest(cert))
            .put("channel","stable").put("size",file.length()).toString().toByteArray()
        val signature=Signature.getInstance("SHA256withECDSA").apply {initSign(pair.private);update(raw)}.sign()
        fun b64(b:ByteArray)=Base64.encodeToString(b,Base64.NO_WRAP)
        val env=JSONObject().put("payload",b64(raw)).put("signature",b64(signature))
        val pin=b64(pair.public.encoded)
        val release=Updates.verify(env,pin,"stable")
        Updates.verifyApk(ctx,file,release)
        assertTrue(runCatching {Updates.verifyApk(ctx,file,release.copy(cert="bad"))}.isFailure)
        assertTrue(runCatching {Updates.verify(env,pin,"beta")}.isFailure)
        assertTrue(runCatching {Updates.verify(env.put("payload",b64(raw+1.toByte())),pin,"stable")}.isFailure)
    }
}
