package com.smartclinic.documents.service;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Exercises the clamd INSTREAM protocol against a minimal fake clamd server. */
class ClamAvScannerTest {
    static final String EICAR = "X5O!P%@AP[4\\PZX54(P^)7CC)7}$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*";

    private static int fakeClamd(int connections) throws Exception {
        ServerSocket ss = new ServerSocket(0);
        Thread t = new Thread(() -> {
            try (ss) {
                for (int i = 0; i < connections; i++) {
                    try (Socket s = ss.accept()) {
                        DataInputStream in = new DataInputStream(s.getInputStream());
                        byte[] cmd = new byte[10];
                        in.readFully(cmd);
                        assertThat(new String(cmd, StandardCharsets.US_ASCII)).isEqualTo("zINSTREAM\0");
                        ByteArrayOutputStream data = new ByteArrayOutputStream();
                        int n;
                        while ((n = in.readInt()) != 0) {
                            byte[] b = new byte[n];
                            in.readFully(b);
                            data.write(b);
                        }
                        String reply = data.toString(StandardCharsets.ISO_8859_1).contains("EICAR-STANDARD-ANTIVIRUS-TEST-FILE")
                                ? "stream: Win.Test.EICAR_HDB-1 FOUND\0" : "stream: OK\0";
                        s.getOutputStream().write(reply.getBytes(StandardCharsets.US_ASCII));
                    }
                }
            } catch (Exception ignored) { }
        });
        t.setDaemon(true);
        t.start();
        return ss.getLocalPort();
    }

    @Test
    void cleanAndInfectedStreams() throws Exception {
        int port = fakeClamd(2);
        var scanner = new ClamAvScanner("127.0.0.1", port, 5000);
        assertThat(scanner.scan(new ByteArrayInputStream(new byte[300_000]))).isInstanceOf(MalwareScanner.Clean.class);
        var r = scanner.scan(new ByteArrayInputStream(EICAR.getBytes(StandardCharsets.US_ASCII)));
        assertThat(r).isInstanceOf(MalwareScanner.Infected.class);
        assertThat(((MalwareScanner.Infected) r).signature()).isEqualTo("Win.Test.EICAR_HDB-1");
    }

    @Test
    void unreachableScannerFailsClosed() {
        var scanner = new ClamAvScanner("127.0.0.1", 1, 1000);
        assertThatThrownBy(() -> scanner.scan(new ByteArrayInputStream(new byte[10])))
                .isInstanceOf(MalwareScanner.ScannerUnavailableException.class);
    }

    @Test
    void errorRepliesAreNotTreatedAsClean() {
        assertThatThrownBy(() -> ClamAvScanner.parse("INSTREAM size limit exceeded. ERROR"))
                .isInstanceOf(MalwareScanner.ScannerUnavailableException.class);
    }
}
