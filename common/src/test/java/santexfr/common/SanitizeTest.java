package santexfr.common;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class SanitizeTest{
    @Test
    void brandPayloadSkipsVarIntLength(){
        final String brand="a".repeat(65);
        final byte[] bytes=brand.getBytes(StandardCharsets.UTF_8);
        final byte[] payload=new byte[bytes.length+1];
        payload[0]=(byte)bytes.length; //65 = 'A' : imprimable, ne doit pas apparaître
        System.arraycopy(bytes,0,payload,1,bytes.length);
        assertEquals(brand,Sanitize.brandPayload(payload));
        assertEquals("vanilla",Sanitize.brandPayload(new byte[]{7,'v','a','n','i','l','l','a'}));
    }

    @Test
    void commandValuesCannotAddArguments(){
        assertEquals("meteor_-s_-perm",Sanitize.forCommand("meteor -s -perm"));
        assertEquals("fabric,_voicechat",Sanitize.forCommand("fabric, voicechat"));
    }

    @Test
    void miniMessageAndDiscordEscaping(){
        assertEquals("\\<red>x",Sanitize.forMiniMessage("<red>x"));
        assertFalse(Sanitize.forDiscord("@everyone").contains("@e"));
    }
}
