package repro;

import java.net.InetAddress;
import java.net.UnknownHostException;
import sun.net.spi.nameservice.NameService;
import sun.net.spi.nameservice.NameServiceDescriptor;

public final class TableNameServiceDescriptor implements NameServiceDescriptor {

    @Override
    public NameService createNameService() {
        return new NameService() {
            @Override
            public InetAddress[] lookupAllHostAddr(final String host) throws UnknownHostException {
                return NameTable.lookup(host);
            }

            @Override
            public String getHostByAddr(final byte[] addr) throws UnknownHostException {
                return NameTable.reverse(addr);
            }
        };
    }

    @Override
    public String getProviderName() {
        return "table";
    }

    @Override
    public String getType() {
        return "dns";
    }
}
