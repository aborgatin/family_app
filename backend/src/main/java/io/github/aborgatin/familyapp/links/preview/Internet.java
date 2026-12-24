package io.github.aborgatin.familyapp.links.preview;

import java.net.InetAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import javax.net.ssl.SSLContext;

/**
 * The way out to other people's sites, so that no test takes it: names, sockets and whose
 * certificates count. It decides nothing: {@link SafeFetch} checks each address and connects to it.
 */
interface Internet {

  /** Every address of the host, a name or an address in any notation. */
  InetAddress[] resolve(String host) throws UnknownHostException;

  /** A socket not connected yet. */
  Socket socket();

  SSLContext tls();
}
