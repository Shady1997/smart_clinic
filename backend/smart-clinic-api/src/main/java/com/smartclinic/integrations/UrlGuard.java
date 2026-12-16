package com.smartclinic.integrations;

import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;

/** Keeps webhooks pointed at the public internet, so they can't be used to reach the clinic's own servers. */
public final class UrlGuard {
    private UrlGuard() {}

    public static URI check(String url, boolean allowPrivate) {
        URI u;
        try {
            u = URI.create(url == null ? "" : url.strip());
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
        if (u.getHost() == null || u.getUserInfo() != null) throw invalid();
        boolean https = "https".equalsIgnoreCase(u.getScheme());
        if (!https && !(allowPrivate && "http".equalsIgnoreCase(u.getScheme()))) throw invalid();
        if (!allowPrivate) {
            try {
                for (InetAddress a : InetAddress.getAllByName(u.getHost())) {
                    if (isPrivate(a)) throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This address points to a private network. Use a public https address.");
                }
            } catch (UnknownHostException e) {
                throw new BusinessException(ErrorCode.VALIDATION_FAILED, "This address could not be found. Check the domain.");
            }
        }
        return u;
    }

    static boolean isPrivate(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress() || a.isMulticastAddress()) return true;
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) {
            int x = b[0] & 0xff, y = b[1] & 0xff;
            return x == 0 || (x == 100 && y >= 64 && y <= 127) || (x == 192 && y == 0 && (b[2] & 0xff) == 0) || (x == 198 && (y == 18 || y == 19)) || x >= 240;
        }
        if (a instanceof Inet6Address) {
            return (b[0] & 0xfe) == 0xfc; // unique local fc00::/7
        }
        return false;
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.VALIDATION_FAILED, "Enter a full https address, e.g. https://example.com/hooks/smart-clinic.");
    }
}
