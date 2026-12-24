package io.github.aborgatin.familyapp.links.preview;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;

/**
 * Which addresses belong to the public internet. All others are the server's own, its network's, or
 * nobody's (IANA's special-purpose registries), and a stranger's Link must never reach them.
 */
final class PublicAddresses {

  /** {@code 192.168.0.0/16}: the addresses whose first {@code bits} are those of {@code start}. */
  private record Block(InetAddress start, int bits) {

    static Block of(String notation) {
      String[] parts = notation.split("/", 2);
      try {
        return new Block(InetAddress.getByName(parts[0]), Integer.parseInt(parts[1]));
      } catch (UnknownHostException e) {
        throw new IllegalArgumentException(notation, e);
      }
    }

    boolean contains(byte[] address) {
      byte[] first = start.getAddress();
      if (address.length != first.length) {
        return false;
      }
      for (int bit = 0; bit < bits; bit++) {
        int mask = 0x80 >> (bit % 8);
        if ((address[bit / 8] & mask) != (first[bit / 8] & mask)) {
          return false;
        }
      }
      return true;
    }
  }

  private static final List<Block> IPV4_NOT_PUBLIC =
      blocks(
          "0.0.0.0/8",
          "10.0.0.0/8",
          "100.64.0.0/10",
          "127.0.0.0/8",
          "169.254.0.0/16",
          "172.16.0.0/12",
          "192.0.0.0/24",
          "192.0.2.0/24",
          "192.88.99.0/24",
          "192.168.0.0/16",
          "198.18.0.0/15",
          "198.51.100.0/24",
          "203.0.113.0/24",
          "224.0.0.0/4",
          "240.0.0.0/4");

  /** Only this part of IPv6 is given out; NAT64, local, multicast and the rest are outside it. */
  private static final Block IPV6_GLOBAL = Block.of("2000::/3");

  /** Teredo and other protocols', documentation, and 6to4, which wraps an IPv4 address. */
  private static final List<Block> IPV6_NOT_PUBLIC =
      blocks("2001::/23", "2001:db8::/32", "2002::/16", "3fff::/20");

  private PublicAddresses() {}

  /** An IPv4 address written as an IPv6 one ({@code ::ffff:…}) already is an IPv4 one here. */
  static boolean contain(InetAddress address) {
    byte[] bytes = address.getAddress();
    if (address instanceof Inet4Address) {
      return IPV4_NOT_PUBLIC.stream().noneMatch(block -> block.contains(bytes));
    }
    return IPV6_GLOBAL.contains(bytes)
        && IPV6_NOT_PUBLIC.stream().noneMatch(block -> block.contains(bytes));
  }

  private static List<Block> blocks(String... notations) {
    return Arrays.stream(notations).map(Block::of).toList();
  }
}
