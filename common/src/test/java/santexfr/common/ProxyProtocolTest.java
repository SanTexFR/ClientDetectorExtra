package santexfr.common;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProxyProtocolTest{
    @Test
    void encodeDecodeRoundTrip(){
        final ProxyProtocol.Message m=new ProxyProtocol.Message(ProxyProtocol.VERDICT,"Notch","SUSPECT|Fake vanilla brand (vanilla + fabric), é");
        assertEquals(m,ProxyProtocol.decode(ProxyProtocol.encode(m)));
    }

    @Test
    void garbageIsRejected(){
        assertNull(ProxyProtocol.decode(new byte[]{1,2,3}));
    }
}
