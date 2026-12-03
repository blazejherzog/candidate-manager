package com.candidate_manager.auth.application;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.regex.Pattern;

final class ClientAddressLimitKey {

    private static final String KEY_PREFIX = "ip:";
    private static final String INVALID_ADDRESS_KEY = KEY_PREFIX + "invalid";
    private static final int MAX_IPV6_LITERAL_LENGTH = 45;
    private static final int MAX_OCTET = 255;
    private static final int IPV6_PREFIX_GROUPS = 4;
    private static final Pattern IPV4_LITERAL = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
    private static final Pattern IPV6_LITERAL = Pattern.compile("[0-9A-Fa-f:][0-9A-Fa-f.]*:[0-9A-Fa-f:.]*");

    private ClientAddressLimitKey() {
    }

    static String of(String clientAddress) {
        if (clientAddress == null) {
            return INVALID_ADDRESS_KEY;
        }
        if (IPV4_LITERAL.matcher(clientAddress).matches()) {
            return ipv4KeyOf(clientAddress);
        }
        if (clientAddress.length() <= MAX_IPV6_LITERAL_LENGTH && IPV6_LITERAL.matcher(clientAddress).matches()) {
            return ipv6KeyOf(clientAddress);
        }
        return INVALID_ADDRESS_KEY;
    }

    private static String ipv4KeyOf(String literal) {
        String[] octets = literal.split("\\.");
        StringBuilder canonical = new StringBuilder();
        for (String octet : octets) {
            int value = Integer.parseInt(octet);
            if (value > MAX_OCTET) {
                return INVALID_ADDRESS_KEY;
            }
            canonical.append(canonical.isEmpty() ? "" : ".").append(value);
        }
        return KEY_PREFIX + canonical;
    }

    private static String ipv6KeyOf(String literal) {
        InetAddress address;
        try {
            address = InetAddress.getByName(literal);
        } catch (UnknownHostException | IllegalArgumentException notAnAddress) {
            return INVALID_ADDRESS_KEY;
        }
        return switch (address) {
            case Inet4Address mappedIpv4 -> KEY_PREFIX + mappedIpv4.getHostAddress();
            case Inet6Address ipv6 -> KEY_PREFIX + slash64PrefixOf(ipv6.getAddress());
            default -> INVALID_ADDRESS_KEY;
        };
    }

    private static String slash64PrefixOf(byte[] address) {
        StringBuilder prefix = new StringBuilder();
        for (int group = 0; group < IPV6_PREFIX_GROUPS; group++) {
            int value = ((address[2 * group] & 0xFF) << 8) | (address[2 * group + 1] & 0xFF);
            prefix.append(Integer.toHexString(value)).append(':');
        }
        return prefix.append(":/64").toString();
    }
}
