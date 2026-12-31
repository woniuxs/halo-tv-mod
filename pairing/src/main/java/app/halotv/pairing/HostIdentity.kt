package app.halotv.pairing

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.bouncycastle.asn1.*
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.*
import java.io.*
import java.security.*
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

/** ADB's legacy RSA signing needs a software key. Seal it at rest with a non-exportable Android key. */
internal object HostIdentity {
    private const val alias = "HaloTV.Pairing.AdbIdentity"
    @Synchronized fun load(context: Context): Pair<PrivateKey,X509Certificate> {
        val file = AtomicFile(File(context.noBackupFilesDir, "paired-host.v1"))
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val secret = store.getKey(alias, null) ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        if (file.baseFile.exists()) {
            val encrypted = file.readFully()
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128,encrypted.copyOfRange(0,12)))
            DataInputStream(cipher.doFinal(encrypted.copyOfRange(12,encrypted.size)).inputStream()).use { input ->
                val n=input.readInt(); require(n in 128..8192)
                val key=ByteArray(n).also(input::readFully)
                val privateKey=KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(key)); key.fill(0)
                return privateKey to (CertificateFactory.getInstance("X.509").generateCertificate(input) as X509Certificate)
            }
        }
        val keys=KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val alg=AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE)
        val cn=X500Name("CN=HaloTV Local Pairing")
        val tbs=V3TBSCertificateGenerator().apply {
            setSerialNumber(ASN1Integer(java.math.BigInteger(96,SecureRandom()).setBit(95)))
            setSignature(alg); setIssuer(cn); setSubject(cn)
            setStartDate(Time(Date(System.currentTimeMillis()-86400000L)))
            setEndDate(Time(Date(System.currentTimeMillis()+20L*365*86400000L)))
            setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(keys.public.encoded))
        }.generateTBSCertificate()
        val sig=Signature.getInstance("SHA256withRSA").run { initSign(keys.private); update(tbs.encoded); sign() }
        val certificate=DERSequence(arrayOf<ASN1Encodable>(tbs,alg,DERBitString(sig))).encoded
        val cert=CertificateFactory.getInstance("X.509").generateCertificate(certificate.inputStream()) as X509Certificate
        val data=ByteArrayOutputStream(); DataOutputStream(data).use {
            val key=keys.private.encoded; it.writeInt(key.size); it.write(key); key.fill(0); it.write(certificate)
        }
        cipher.init(Cipher.ENCRYPT_MODE,secret)
        val out=file.startWrite()
        try { out.write(cipher.iv); out.write(cipher.doFinal(data.toByteArray())); file.finishWrite(out) }
        catch(e:Throwable){ file.failWrite(out); throw e }
        return keys.private to cert
    }
}
