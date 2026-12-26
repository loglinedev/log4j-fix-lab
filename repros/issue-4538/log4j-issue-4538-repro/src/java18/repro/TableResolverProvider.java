package repro;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.Arrays;
import java.util.stream.Stream;

public final class TableResolverProvider extends InetAddressResolverProvider {

    @Override
    public InetAddressResolver get(final Configuration configuration) {
        return new InetAddressResolver() {
            @Override
            public Stream<InetAddress> lookupByName(final String host, final LookupPolicy lookupPolicy)
                    throws UnknownHostException {
                return Arrays.stream(NameTable.lookup(host));
            }

            @Override
            public String lookupByAddress(final byte[] addr) throws UnknownHostException {
                return NameTable.reverse(addr);
            }
        };
    }

    @Override
    public String name() {
        return "table";
    }
}
