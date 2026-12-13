package com.hatch.engine.run;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// Which addresses a Webhook step may call: https only, and only hosts whose every IP is public, so a bot can't be pointed
// at Hatch's own services, the server's metadata or anything on a private network (SSRF). Checked on every call, not at
// publish, because a host's DNS can change after. Messages name the host only: a URL can carry the business's own keys.
@Component
class WebhookAddresses {

    private final boolean allowLocalhostForTests;

    // Only the engine's own tests set this, to call a plain http server on localhost
    WebhookAddresses(@Value("${hatch.engine.webhooks.allow-localhost-for-tests:false}") boolean allowLocalhostForTests) {
        this.allowLocalhostForTests = allowLocalhostForTests;
    }

    URI checked(String url) {
        URI address = parsed(url);
        if (allowLocalhostForTests && "localhost".equals(address.getHost())) return address;
        if (!"https".equalsIgnoreCase(address.getScheme())) throw new WebhookCallFailedException("The address on " + address.getHost() + " isn't https://");
        for (InetAddress ip : ipsOf(address.getHost())) {
            if (!isPublic(ip)) throw new WebhookCallFailedException(address.getHost() + " leads to " + ip.getHostAddress() + ", which isn't a public address");
        }
        return address;
    }

    // Private (10/8, 172.16/12, 192.168/16, fc00::/7), loopback, link-local (169.254/16, the cloud metadata address),
    // carrier-grade NAT (100.64/10), "this network" (0/8), any-address and multicast are all off limits
    static boolean isPublic(InetAddress ip) {
        if (ip.isLoopbackAddress() || ip.isAnyLocalAddress() || ip.isLinkLocalAddress()) return false;
        if (ip.isSiteLocalAddress() || ip.isMulticastAddress()) return false;
        byte[] bytes = ip.getAddress();
        if (ip instanceof Inet4Address) return bytes[0] != 0 && !isCarrierGradeNat(bytes);
        return (bytes[0] & 0xfe) != 0xfc;
    }

    private static boolean isCarrierGradeNat(byte[] ipv4) {
        return (ipv4[0] & 0xff) == 100 && (ipv4[1] & 0xc0) == 64;
    }

    private static URI parsed(String url) {
        URI address = parsedOrNull(url);
        if (address == null || address.getHost() == null) throw new WebhookCallFailedException("The step's address isn't a full web address");
        return address;
    }

    private static URI parsedOrNull(String url) {
        try {
            return URI.create(url.strip());
        } catch (IllegalArgumentException notAnAddress) {
            return null;
        }
    }

    private static InetAddress[] ipsOf(String host) {
        try {
            return InetAddress.getAllByName(host);
        } catch (UnknownHostException unknown) {
            throw new WebhookCallFailedException("Couldn't find " + host);
        }
    }
}
