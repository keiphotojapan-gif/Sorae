import com.android.apksig.ApkVerifier;
import java.io.File;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Use the SDK's verification API, not the human-readable apksigner CLI output.
 * No private key is needed to verify an APK or hash its public certificate.
 */
class VerifyApkSigner {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected one APK");
        ApkVerifier.Result verified = new ApkVerifier.Builder(new File(args[0])).build().verify();
        if (!verified.isVerified()) {
            System.err.println("APK signature verification failed");
            System.exit(10);
        }
        var signers = verified.getSignerCertificates();
        if (signers.size() != 1) {
            System.err.println("Expected one verified APK signer; found " + signers.size());
            System.exit(11);
        }
        // Sorae currently requires the same certificate throughout its lifetime.
        if (verified.isVerifiedUsingV31Scheme()) {
            System.err.println("APK v3.1 key rotation is not supported by this release channel");
            System.exit(12);
        }
        var cert = signers.get(0);
        var digest = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
        System.out.println("SoraeSignerSHA256=" + HexFormat.of().formatHex(digest));
    }
}
