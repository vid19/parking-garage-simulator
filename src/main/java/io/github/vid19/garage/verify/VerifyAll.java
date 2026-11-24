package io.github.vid19.garage.verify;

/**
 * Runs every verification program and exits non-zero if any fails. Use it after every change:
 * {@code mvn -q compile exec:java -Dexec.mainClass=io.github.vid19.garage.verify.VerifyAll}
 */
public final class VerifyAll {

    private VerifyAll() {
    }

    public static void main(String[] args) throws Exception {
        boolean ok = ConcurrencyStressTest.run(3_000);
        ok &= DbAtomicityTest.run(3_000);
        ok &= NetworkRaceTest.run();
        System.out.println(ok ? "ALL CHECKS PASSED" : "SOME CHECKS FAILED");
        System.exit(ok ? 0 : 1);
    }
}
