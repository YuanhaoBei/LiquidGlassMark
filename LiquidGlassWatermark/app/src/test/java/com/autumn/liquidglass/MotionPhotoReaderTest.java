package com.autumn.liquidglass;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class MotionPhotoReaderTest {
    @Test
    public void recognizesXiaomiMicroVideo() {
        String xmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    <rdf:Description rdf:about=""
                        xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                        xmlns:MiCamera="http://ns.xiaomi.com/photos/1.0/camera/"
                        GCamera:MicroVideoVersion="1"
                        GCamera:MicroVideo="1"
                        GCamera:MicroVideoOffset="128"
                        MiCamera:XMPMeta="&lt;lenswatermark offset=&quot;1&quot; /&gt;"/>
                  </rdf:RDF>
                </x:xmpmeta>
                """;
        byte[] subimage = new byte[]{(byte) 0xff, (byte) 0xd8, 0x01, 0x02};
        byte[] watermark = new byte[]{(byte) 0x89, 0x50, 0x4e, 0x47, 0x03, 0x04};
        byte[] bytes = buildMotionJpeg(
                xmp,
                concat(subimage, watermark),
                128
        );

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.RECOGNIZED, result.getStatus());
        MotionPhotoInfo info = result.getInfo();
        assertEquals(MotionPhotoFormat.XIAOMI_MICRO_VIDEO, info.getFormat());
        assertEquals(bytes.length - 128L, info.getVideoOffset());
        assertEquals(128L, info.getVideoLength());
        assertEquals("mp42", info.getMp4Brand());
        assertEquals(bytes.length, info.getVideoEnd());
        assertNull(result.getReason());
    }

    @Test
    public void recognizesGoogleContainerDirectory() {
        String placeholder = "000";
        String xmpTemplate = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    <rdf:Description rdf:about=""
                        xmlns:Container="http://ns.google.com/photos/1.0/container/"
                        xmlns:Item="http://ns.google.com/photos/1.0/container/item/">
                      <Container:Directory>
                        <rdf:Seq>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"
                                Item:Length="%s" Item:Padding="0"/>
                          </rdf:li>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto"
                                Item:Length="96" Item:Padding="0"/>
                          </rdf:li>
                        </rdf:Seq>
                      </Container:Directory>
                    </rdf:Description>
                  </rdf:RDF>
                </x:xmpmeta>
                """.formatted(placeholder);

        byte[] probe = buildMotionJpeg(xmpTemplate, new byte[0], 96);
        long primaryLength = probe.length - 96L;
        assertEquals(placeholder.length(), String.valueOf(primaryLength).length());
        String xmp = xmpTemplate.replace(placeholder, String.valueOf(primaryLength));
        byte[] bytes = buildMotionJpeg(xmp, new byte[0], 96);

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.RECOGNIZED, result.getStatus());
        MotionPhotoInfo info = result.getInfo();
        assertEquals(MotionPhotoFormat.GOOGLE_CONTAINER, info.getFormat());
        assertEquals(primaryLength, info.getVideoOffset());
        assertEquals(96L, info.getVideoLength());
    }

    @Test
    public void recognizesGoogleContainerWithZeroPrimaryLength() {
        String xmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    <rdf:Description rdf:about=""
                        xmlns:Container="http://ns.google.com/photos/1.0/container/"
                        xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                        xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                        xmlns:VCamera="http://ns.vivo.com/photos/1.0/camera/"
                      GCamera:MotionPhoto="1"
                      GCamera:MotionPhotoVersion="1"
                      VCamera:VMotionPhotoVersion="1">
                      <Container:Directory>
                        <rdf:Seq>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"
                              Item:Length="0" Item:Padding="0"/>
                          </rdf:li>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto"
                              Item:Length="112" Item:Padding="0"/>
                          </rdf:li>
                        </rdf:Seq>
                      </Container:Directory>
                    </rdf:Description>
                  </rdf:RDF>
                </x:xmpmeta>
                """;
        byte[] bytes = buildMotionJpeg(xmp, new byte[0], 112);

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.RECOGNIZED, result.getStatus());
        assertNull(result.getReason());
        MotionPhotoInfo info = result.getInfo();
        assertEquals(MotionPhotoFormat.GOOGLE_CONTAINER, info.getFormat());
        assertEquals(bytes.length - 112L, info.getVideoOffset());
        assertEquals(112L, info.getVideoLength());
    }

    @Test
    public void treatsJpegWithoutMotionMetadataAsStaticPhoto() {
        byte[] bytes = buildMotionJpeg(
                "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"></x:xmpmeta>",
                new byte[0],
                96
        );

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.STATIC_PHOTO, result.getStatus());
        assertNull(result.getInfo());
    }

    @Test
    public void recognizesOplusContainerWithoutPrimaryLength() {
        String xmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    <rdf:Description rdf:about=""
                        xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                        xmlns:OpCamera="http://ns.oplus.com/photos/1.0/camera/"
                        xmlns:Container="http://ns.google.com/photos/1.0/container/"
                        xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                        GCamera:MotionPhoto="1"
                        GCamera:MotionPhotoVersion="1"
                        OpCamera:MotionPhotoOwner="oplus"
                        OpCamera:OLivePhotoVersion="2"
                        OpCamera:VideoLength="96">
                      <Container:Directory>
                        <rdf:Seq>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"/>
                          </rdf:li>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto"
                                Item:Length="112"/>
                          </rdf:li>
                        </rdf:Seq>
                      </Container:Directory>
                    </rdf:Description>
                  </rdf:RDF>
                </x:xmpmeta>
                """;
        byte[] bytes = buildMotionJpeg(xmp, new byte[0], 112);

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.RECOGNIZED, result.getStatus());
        assertNull(result.getReason());
        MotionPhotoInfo info = result.getInfo();
        assertEquals(MotionPhotoFormat.OPLUS_CONTAINER_WITHOUT_PRIMARY_LENGTH, info.getFormat());
        assertEquals(bytes.length - 112L, info.getVideoOffset());
        assertEquals(112L, info.getVideoLength());
        assertEquals(96L, info.getMp4PayloadLength());
        assertEquals(16L, info.getTrailingVendorDataLength());
    }

    @Test
    public void recognizesOplusLayoutWithoutTrailingVendorData() {
        String xmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:Description rdf:about=""
                      xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                      xmlns:OpCamera="http://ns.oplus.com/photos/1.0/camera/"
                      xmlns:Container="http://ns.google.com/photos/1.0/container/"
                      xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                      OpCamera:MotionPhotoOwner="oplus"
                      OpCamera:VideoLength="112">
                    <Container:Directory><rdf:Seq>
                      <rdf:li><Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"/></rdf:li>
                      <rdf:li><Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="112"/></rdf:li>
                    </rdf:Seq></Container:Directory>
                  </rdf:Description>
                </x:xmpmeta>
                """;
        byte[] bytes = buildMotionJpeg(xmp, new byte[0], 112);

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.RECOGNIZED, result.getStatus());
        assertEquals(112L, result.getInfo().getMp4PayloadLength());
        assertEquals(0L, result.getInfo().getTrailingVendorDataLength());
    }

    @Test
    public void recognizesVivoContainerWithGainMap() {
        String xmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    <rdf:Description rdf:about=""
                        xmlns:Container="http://ns.google.com/photos/1.0/container/"
                        xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                        xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                        xmlns:VCamera="http://ns.vivo.com/photos/1.0/camera/"
                      GCamera:MotionPhoto="1"
                      GCamera:MotionPhotoVersion="1"
                      VCamera:VMotionPhotoVersion="1"
                      VCamera:VMotionPhotoSource="1">
                      <Container:Directory>
                        <rdf:Seq>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"/>
                          </rdf:li>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Semantic="GainMap" Item:Mime="image/jpeg" Item:Length="96"/>
                          </rdf:li>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto"
                              Item:Length="112" Item:Padding="0"/>
                          </rdf:li>
                        </rdf:Seq>
                      </Container:Directory>
                    </rdf:Description>
                  </rdf:RDF>
                </x:xmpmeta>
                """;
        byte[] bytes = buildMotionJpeg(xmp, new byte[96], 112);

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.RECOGNIZED, result.getStatus());
        assertNull(result.getReason());
        MotionPhotoInfo info = result.getInfo();
        assertEquals(MotionPhotoFormat.CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH, info.getFormat());
        assertEquals(bytes.length - 112L, info.getVideoOffset());
        assertEquals(112L, info.getVideoLength());
        assertEquals(96L, info.getGainMapLength());
        assertEquals(112L, info.getMp4PayloadLength());
        assertEquals(0L, info.getTrailingVendorDataLength());
        assertEquals("mp42", info.getMp4Brand());
    }

    @Test
    public void recognizesReno14GainMapWithZeroPrimaryLengthAndTail() {
        String xmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    <rdf:Description rdf:about=""
                        xmlns:Container="http://ns.google.com/photos/1.0/container/"
                        xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                        xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                        xmlns:OpCamera="http://ns.oplus.com/photos/1.0/camera/"
                      GCamera:MotionPhoto="1"
                      GCamera:MotionPhotoVersion="1"
                      OpCamera:VideoLength="64">
                      <Container:Directory>
                        <rdf:Seq>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"
                              Item:Length="0" Item:Padding="0"/>
                          </rdf:li>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Semantic="GainMap" Item:Mime="image/jpeg"
                              Item:Length="16" Item:Padding="0"/>
                          </rdf:li>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto"
                              Item:Length="96" Item:Padding="0"/>
                          </rdf:li>
                        </rdf:Seq>
                      </Container:Directory>
                    </rdf:Description>
                  </rdf:RDF>
                </x:xmpmeta>
                """;
        byte[] bytes = buildMotionJpeg(xmp, new byte[96], 96);

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.RECOGNIZED, result.getStatus());
        assertNull(result.getReason());
        MotionPhotoInfo info = result.getInfo();
        assertEquals(MotionPhotoFormat.CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH, info.getFormat());
        assertEquals(bytes.length - 96L, info.getVideoOffset());
        assertEquals(96L, info.getVideoLength());
        assertEquals(16L, info.getGainMapLength());
        assertEquals(64L, info.getMp4PayloadLength());
        assertEquals(32L, info.getTrailingVendorDataLength());
    }

    @Test
    public void rejectsOplusLayoutWithoutStandardVideoLength() {
        String xmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:Description rdf:about=""
                      xmlns:OpCamera="http://ns.oplus.com/photos/1.0/camera/"
                      xmlns:Container="http://ns.google.com/photos/1.0/container/"
                      xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                      OpCamera:MotionPhotoOwner="oplus">
                    <Container:Directory><rdf:Seq>
                      <rdf:li><Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"/></rdf:li>
                      <rdf:li><Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="112"/></rdf:li>
                    </rdf:Seq></Container:Directory>
                  </rdf:Description>
                </x:xmpmeta>
                """;
        byte[] bytes = buildMotionJpeg(xmp, new byte[0], 112);

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.INVALID, result.getStatus());
        assertEquals("缺少 OPLUS 标准 MP4 长度字段：OpCamera:VideoLength", result.getReason());
    }

    @Test
    public void rejectsInvalidMotionOffset() {
        String xmp = """
                <rdf:Description xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                    GCamera:MicroVideoOffset="4096"/>
                """;
        byte[] bytes = buildMotionJpeg(xmp, new byte[0], 96);

        MotionPhotoParseResult result = MotionPhotoReader.INSTANCE.parse(bytes);

        assertEquals(MotionPhotoStatus.INVALID, result.getStatus());
        assertEquals("视频段起点落在 JPEG 元数据内", result.getReason());
    }

    private byte[] buildMotionJpeg(
            String xmp,
            byte[] tailBeforeVideo,
            int videoLength
    ) {
        byte[] xmpHeader = "http://ns.adobe.com/xap/1.0/\u0000"
                .getBytes(StandardCharsets.ISO_8859_1);
        byte[] xmpPayload = concat(
                xmpHeader,
                xmp.getBytes(StandardCharsets.UTF_8)
        );
        if (xmpPayload.length + 2 > 0xffff) {
            throw new IllegalArgumentException("Test XMP segment is too large");
        }

        byte[] prefix = new byte[]{
                (byte) 0xff, (byte) 0xd8,
                (byte) 0xff, (byte) 0xe1,
                (byte) ((xmpPayload.length + 2) >> 8),
                (byte) ((xmpPayload.length + 2) & 0xff)
        };
        byte[] scanSegment = new byte[]{
                (byte) 0xff, (byte) 0xdb, 0x00, 0x04, 0x11, 0x22
        };
        byte[] startOfScan = new byte[]{
                (byte) 0xff, (byte) 0xda, 0x00, 0x0c,
                0x01, 0x00, 0x00, 0x3f, 0x00, 0x00, 0x00, 0x00
        };
        byte[] entropyData = new byte[128];
        for (int index = 0; index < entropyData.length; index++) {
            entropyData[index] = (byte) (index * 19);
        }

        return concat(
                prefix,
                xmpPayload,
                scanSegment,
                startOfScan,
                entropyData,
                tailBeforeVideo,
                buildMp4(videoLength)
        );
    }

    private byte[] buildMp4(int length) {
        if (length < 12) {
            throw new IllegalArgumentException("MP4 length must be at least 12");
        }
        byte[] result = new byte[length];
        result[3] = 24;
        System.arraycopy(
                "ftypmp42".getBytes(StandardCharsets.ISO_8859_1),
                0,
                result,
                4,
                8
        );
        for (int index = 12; index < length; index++) {
            result[index] = (byte) (index * 31);
        }
        return result;
    }

    private byte[] concat(byte[]... arrays) {
        int length = 0;
        for (byte[] array : arrays) {
            length += array.length;
        }
        byte[] result = new byte[length];
        int position = 0;
        for (byte[] array : arrays) {
            System.arraycopy(array, 0, result, position, array.length);
            position += array.length;
        }
        return result;
    }
}
