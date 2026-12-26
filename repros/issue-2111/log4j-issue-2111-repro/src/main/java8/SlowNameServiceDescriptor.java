import java.net.InetAddress;
import java.net.UnknownHostException;
import sun.net.spi.nameservice.NameService;
import sun.net.spi.nameservice.NameServiceDescriptor;

public class SlowNameServiceDescriptor implements NameServiceDescriptor {
    @Override
    public NameService createNameService() {
        final long delay = Long.getLong("repro.delay.ms", 5000L);
        return new NameService() {
            @Override
            public InetAddress[] lookupAllHostAddr(String host) throws UnknownHostException {
                pause("lookupAllHostAddr " + host);
                return new InetAddress[] {InetAddress.getByAddress(host, new byte[] {127, 0, 0, 1})};
            }

            @Override
            public String getHostByAddr(byte[] addr) throws UnknownHostException {
                pause("getHostByAddr");
                return "repro-host.example";
            }

            private void pause(String what) {
                System.out.println("[name service] " + what + ", sleeping " + delay + " ms");
                try {
                    Thread.sleep(delay);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
    }

    @Override
    public String getProviderName() {
        return "repro";
    }

    @Override
    public String getType() {
        return "slow";
    }
}
