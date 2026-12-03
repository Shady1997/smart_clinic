package com.smartclinic.documents.service;

import com.smartclinic.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Scans a stream with clamd using the INSTREAM protocol over TCP:
 * "zINSTREAM\0", then chunks of [4-byte big-endian length][bytes], then a zero-length chunk.
 * Replies: "stream: OK", "stream: <Signature> FOUND", or "... ERROR".
 * Any connection problem, timeout or ERROR reply is treated as "unavailable" so uploads fail closed.
 */
@Component
@ConditionalOnProperty(name = "app.scanning.type", havingValue = "clamav")
public class ClamAvScanner implements MalwareScanner {
    private static final Logger log = LoggerFactory.getLogger(ClamAvScanner.class);
    private static final int CHUNK = 64 * 1024;
    private final String host;
    private final int port;
    private final int timeoutMs;

    @org.springframework.beans.factory.annotation.Autowired
    public ClamAvScanner(AppProperties props) {
        this(props.scanning().clamavHost(), props.scanning().clamavPort(), (int) props.scanning().timeout().toMillis());
        log.info("Malware scanning: ClamAV at {}:{}", host, port);
    }

    ClamAvScanner(String host, int port, int timeoutMs) {
        this.host = host;
        this.port = port;
        this.timeoutMs = timeoutMs;
    }

    @Override
    public Result scan(InputStream content) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), Math.min(timeoutMs, 10_000));
            socket.setSoTimeout(timeoutMs);
            OutputStream out = new BufferedOutputStream(socket.getOutputStream());
            out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
            byte[] buf = new byte[CHUNK];
            int n;
            while ((n = content.read(buf)) > 0) {
                out.write(new byte[]{(byte) (n >>> 24), (byte) (n >>> 16), (byte) (n >>> 8), (byte) n});
                out.write(buf, 0, n);
            }
            out.write(new byte[]{0, 0, 0, 0});
            out.flush();
            String reply = readReply(socket.getInputStream());
            return parse(reply);
        } catch (IOException e) {
            throw new ScannerUnavailableException("ClamAV is not reachable", e);
        }
    }

    static Result parse(String reply) {
        String r = reply.trim();
        if (r.endsWith("OK")) return new Clean();
        if (r.endsWith("FOUND")) {
            String sig = r.substring(r.indexOf(':') + 1, r.length() - "FOUND".length()).trim();
            return new Infected(sig);
        }
        // e.g. "INSTREAM size limit exceeded. ERROR"
        throw new ScannerUnavailableException("ClamAV error: " + r, null);
    }

    private static String readReply(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1 && c != 0) b.write(c);
        return b.toString(StandardCharsets.US_ASCII);
    }
}
