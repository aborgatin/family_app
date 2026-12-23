package io.github.aborgatin.familyapp.links.preview;

import java.net.InetAddress;
import java.net.Socket;
import java.net.UnknownHostException;
import java.security.NoSuchAlgorithmException;
import javax.net.ssl.SSLContext;
import org.springframework.stereotype.Component;

/** The JDK's names, sockets and trusted certificates. */
@Component
class RealInternet implements Internet {

  @Override
  public InetAddress[] resolve(String host) throws UnknownHostException {
    return InetAddress.getAllByName(host);
  }

  @Override
  public Socket socket() {
    return new Socket();
  }

  @Override
  public SSLContext tls() {
    try {
      return SSLContext.getDefault();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
