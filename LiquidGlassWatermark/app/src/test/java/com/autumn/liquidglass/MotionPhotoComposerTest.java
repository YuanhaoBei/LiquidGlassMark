package com.autumn.liquidglass;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class MotionPhotoComposerTest {
    @Test
    public void composesXiaomiMicroVideoAndReplacesStaleXmp() throws Exception {
        File directory = Files.createTempDirectory("xiaomi-motion").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File output = new File(directory, "output.jpg");
        String staleXmp = """
                <rdf:Description xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                    GCamera:MicroVideoOffset="4096"/>
                """;
        Files.write(staticJpeg.toPath(), buildMotionJpeg(staleXmp));
        byte[] videoBytes = buildMp4(96);
        Files.write(video.toPath(), videoBytes);

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo(MotionPhotoFormat.XIAOMI_MICRO_VIDEO, 96L),
                output,
                sha256(videoBytes)
        );

        assertTrue(result.getError(), result.getComposition() != null);
        MotionPhotoComposition composition = result.getComposition();
        assertEquals(MotionPhotoFormat.XIAOMI_MICRO_VIDEO, composition.getFormat());
        assertEquals(96L, composition.getVideoLength());
        assertEquals(output.length() - 96L, composition.getVideoOffset());
        assertEquals(sha256(videoBytes), composition.getVideoSha256());

        MotionPhotoParseResult parsed = MotionPhotoReader.INSTANCE.parse(output);
        assertEquals(MotionPhotoStatus.RECOGNIZED, parsed.getStatus());
        assertEquals(MotionPhotoFormat.XIAOMI_MICRO_VIDEO, parsed.getInfo().getFormat());
        assertEquals(composition.getVideoOffset(), parsed.getInfo().getVideoOffset());
        assertEquals(96L, parsed.getInfo().getVideoLength());
    }

    @Test
    public void composesGoogleContainerWithStablePrimaryLength() throws Exception {
        File directory = Files.createTempDirectory("container-motion").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File output = new File(directory, "output.jpg");
        Files.write(staticJpeg.toPath(), buildMotionJpeg("<x:xmpmeta xmlns:x=\"adobe:ns:meta/\"/>"));
        byte[] videoBytes = buildMp4(96);
        Files.write(video.toPath(), videoBytes);

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo(MotionPhotoFormat.GOOGLE_CONTAINER, 96L),
                output,
                sha256(videoBytes)
        );

        assertNotNull(result.getComposition());
        MotionPhotoParseResult parsed = MotionPhotoReader.INSTANCE.parse(output);
        assertEquals(MotionPhotoStatus.RECOGNIZED, parsed.getStatus());
        assertEquals(MotionPhotoFormat.GOOGLE_CONTAINER, parsed.getInfo().getFormat());
        assertEquals(output.length() - 96L, parsed.getInfo().getVideoOffset());
        assertEquals(96L, parsed.getInfo().getVideoLength());
    }

    @Test
    public void composesOplusOpaquePayloadAndUpdatesPrivateVideoLength() throws Exception {
        File directory = Files.createTempDirectory("oplus-motion").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File opaquePayload = new File(directory, "opaque.mp4");
        File watermarkedPayload = new File(directory, "watermarked-opaque.mp4");
        File output = new File(directory, "output.jpg");
        String originalXmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    <rdf:Description rdf:about=""
                        xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                        xmlns:OpCamera="http://ns.oplus.com/photos/1.0/camera/"
                        xmlns:Container="http://ns.google.com/photos/1.0/container/"
                        xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                        GCamera:MotionPhoto="1"
                        GCamera:MotionPhotoVersion="1"
                        GCamera:MotionPhotoPresentationTimestampUs="1508085"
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
                                Item:Length="104"/>
                          </rdf:li>
                        </rdf:Seq>
                      </Container:Directory>
                    </rdf:Description>
                  </rdf:RDF>
                </x:xmpmeta>
                """;
        Files.write(staticJpeg.toPath(), buildMotionJpeg(originalXmp));
        byte[] originalPayload = concat(buildMp4(96), new byte[]{9, 8, 7, 6, 5, 4, 3, 2});
        byte[] changedPayload = concat(buildMp4(140), new byte[]{9, 8, 7, 6, 5, 4, 3, 2});
        Files.write(opaquePayload.toPath(), originalPayload);
        Files.write(watermarkedPayload.toPath(), changedPayload);

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                watermarkedPayload,
                sourceInfo(
                        MotionPhotoFormat.OPLUS_CONTAINER_WITHOUT_PRIMARY_LENGTH,
                        104L,
                        96L
                ),
                output,
                sha256(changedPayload),
                null,
                originalXmp
        );

        assertTrue(result.getError(), result.getComposition() != null);
        String outputText = new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8);
        MotionPhotoParseResult parsed = MotionPhotoReader.INSTANCE.parse(output);
        assertEquals(MotionPhotoStatus.RECOGNIZED, parsed.getStatus());
        assertEquals(MotionPhotoFormat.OPLUS_CONTAINER_WITHOUT_PRIMARY_LENGTH, parsed.getInfo().getFormat());
        assertEquals(output.length() - 148L, parsed.getInfo().getVideoOffset());
        assertEquals(148L, parsed.getInfo().getVideoLength());
        assertEquals(140L, parsed.getInfo().getMp4PayloadLength());
        assertEquals(8L, parsed.getInfo().getTrailingVendorDataLength());
        assertTrue(outputText.contains("OpCamera:VideoLength=\"140\""));
        assertTrue(outputText.contains("OpCamera:OLivePhotoVersion=\"2\""));
        assertFalse(outputText.contains("OpCamera:VideoLength=\"96\""));
    }

    @Test
    public void composesVivoContainerPreservingGainMap() throws Exception {
        File directory = Files.createTempDirectory("vivo-motion").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File gainMap = new File(directory, "gainmap.jpg");
        File output = new File(directory, "output.jpg");
        String originalXmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    <rdf:Description rdf:about=""
                        xmlns:Container="http://ns.google.com/photos/1.0/container/"
                        xmlns:Item="http://ns.google.com/photos/1.0/container/item/"
                        xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                        xmlns:VCamera="http://ns.vivo.com/photos/1.0/camera/"
                      GCamera:MotionPhoto="1"
                      GCamera:MotionPhotoVersion="1"
                      GCamera:MotionPhotoPresentationTimestampUs="1146203"
                      VCamera:VMotionPhotoVersion="1"
                      VCamera:VMotionPhotoSource="1"
                      VCamera:VMediaKitVersion="1.0.0.9">
                      <Container:Directory>
                        <rdf:Seq>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary"/>
                          </rdf:li>
                          <rdf:li rdf:parseType="Resource">
                            <Container:Item Item:Semantic="GainMap" Item:Mime="image/jpeg" Item:Length="8"/>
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
        Files.write(staticJpeg.toPath(), buildMotionJpeg(originalXmp));
        byte[] videoBytes = buildMp4(96);
        Files.write(video.toPath(), videoBytes);
        byte[] gainMapBytes = {(byte) 0x88, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07};
        Files.write(gainMap.toPath(), gainMapBytes);

        MotionPhotoInfo sourceInfo = new MotionPhotoInfo(
                MotionPhotoFormat.CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH,
                0L,
                0L,
                96L,
                "mp42",
                java.util.List.of(
                        new PayloadSegment(PayloadSegmentKind.GAIN_MAP, 8L),
                        new PayloadSegment(PayloadSegmentKind.STANDARD_MP4, 96L)
                )
        );

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo,
                output,
                sha256(videoBytes),
                gainMap,
                originalXmp
        );

        assertTrue(result.getError(), result.getComposition() != null);
        String outputText = new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8);
        MotionPhotoParseResult parsed = MotionPhotoReader.INSTANCE.parse(output);
        assertEquals(MotionPhotoStatus.RECOGNIZED, parsed.getStatus());
        assertEquals(MotionPhotoFormat.CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH, parsed.getInfo().getFormat());
        assertEquals(output.length() - 96L, parsed.getInfo().getVideoOffset());
        assertEquals(96L, parsed.getInfo().getVideoLength());
        assertEquals(8L, parsed.getInfo().getGainMapLength());
        assertTrue(outputText.contains("VCamera:VMotionPhotoVersion=\"1\""));
        assertTrue(outputText.contains("VCamera:VMediaKitVersion=\"1.0.0.9\""));
        assertTrue(outputText.contains("Item:Semantic=\"GainMap\""));
        assertEquals(2, countOccurrences(outputText, "Item:Length"));
        int gainMapIndex = indexOf(outputBytes(output), gainMapBytes);
        int videoIndex = indexOf(outputBytes(output), videoBytes);
        assertTrue(gainMapIndex >= 0);
        assertTrue(videoIndex > gainMapIndex);
    }

    private static int countOccurrences(String text, String pattern) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(pattern, index)) >= 0) {
            count++;
            index += pattern.length();
        }
        return count;
    }

    private static byte[] outputBytes(File file) throws Exception {
        return Files.readAllBytes(file.toPath());
    }

    @Test
    public void composesReno14GainMapWithTailAndStripsZeroPrimaryLength() throws Exception {
        File directory = Files.createTempDirectory("reno14-motion").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File gainMap = new File(directory, "gainmap.jpg");
        File output = new File(directory, "output.jpg");
        String originalXmp = """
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
        Files.write(staticJpeg.toPath(), buildMotionJpeg(originalXmp));
        byte[] videoBytes = buildMp4(96);
        Files.write(video.toPath(), videoBytes);
        byte[] gainMapBytes = {(byte) 0x77, 0x11, 0x22, 0x33, 0x44, 0x55, 0x66, (byte) 0x88,
                0x10, 0x20, 0x30, 0x40, 0x50, 0x60, 0x70, (byte) 0x90};
        Files.write(gainMap.toPath(), gainMapBytes);

        MotionPhotoInfo sourceInfo = new MotionPhotoInfo(
                MotionPhotoFormat.CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH,
                0L,
                0L,
                96L,
                "mp42",
                java.util.List.of(
                        new PayloadSegment(PayloadSegmentKind.GAIN_MAP, 16L),
                        new PayloadSegment(PayloadSegmentKind.STANDARD_MP4, 64L),
                        new PayloadSegment(PayloadSegmentKind.VENDOR_TAIL, 32L)
                )
        );

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo,
                output,
                sha256(videoBytes),
                gainMap,
                originalXmp
        );

        assertTrue(result.getError(), result.getComposition() != null);
        String outputText = new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8);
        MotionPhotoParseResult parsed = MotionPhotoReader.INSTANCE.parse(output);
        assertEquals(MotionPhotoStatus.RECOGNIZED, parsed.getStatus());
        assertEquals(MotionPhotoFormat.CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH, parsed.getInfo().getFormat());
        assertEquals(output.length() - 96L, parsed.getInfo().getVideoOffset());
        assertEquals(16L, parsed.getInfo().getGainMapLength());
        assertEquals(64L, parsed.getInfo().getMp4PayloadLength());
        assertEquals(32L, parsed.getInfo().getTrailingVendorDataLength());
        assertTrue(outputText.contains("OpCamera:VideoLength=\"64\""));
        assertEquals(3, countOccurrences(outputText, "Item:Length"));
        int gainMapIndex = indexOf(outputBytes(output), gainMapBytes);
        int videoIndex = indexOf(outputBytes(output), videoBytes);
        assertTrue(gainMapIndex >= 0);
        assertTrue(videoIndex > gainMapIndex);
    }

    @Test
    public void composesReno14WithExifSizeDelta() throws Exception {
        File directory = Files.createTempDirectory("reno14-exif-delta").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File gainMap = new File(directory, "gainmap.jpg");
        File output = new File(directory, "output.jpg");
        String originalXmp = """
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
        byte[] smallStaticExif = buildExifSegment(new byte[]{1, 2, 3});
        Files.write(staticJpeg.toPath(), buildMotionJpeg(originalXmp, smallStaticExif));
        byte[] videoBytes = buildMp4(96);
        Files.write(video.toPath(), videoBytes);
        byte[] gainMapBytes = {(byte) 0xA1, 0x12, 0x34, 0x56, 0x78, (byte) 0x9A, (byte) 0xBC, (byte) 0xDE,
                0x0F, 0x1E, 0x2D, 0x3C, 0x4B, 0x5A, 0x69, 0x78};
        Files.write(gainMap.toPath(), gainMapBytes);
        byte[] largeSourceExif = buildExifSegment(new byte[100]);

        MotionPhotoInfo sourceInfo = new MotionPhotoInfo(
                MotionPhotoFormat.CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH,
                0L,
                0L,
                96L,
                "mp42",
                java.util.List.of(
                        new PayloadSegment(PayloadSegmentKind.GAIN_MAP, 16L),
                        new PayloadSegment(PayloadSegmentKind.STANDARD_MP4, 64L),
                        new PayloadSegment(PayloadSegmentKind.VENDOR_TAIL, 32L)
                )
        );

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo,
                output,
                sha256(videoBytes),
                gainMap,
                originalXmp,
                largeSourceExif
        );

        assertTrue(result.getError(), result.getComposition() != null);
        MotionPhotoParseResult parsed = MotionPhotoReader.INSTANCE.parse(output);
        assertEquals(MotionPhotoStatus.RECOGNIZED, parsed.getStatus());
        assertEquals(MotionPhotoFormat.CONTAINER_WITH_GAINMAP_MISSING_PRIMARY_LENGTH, parsed.getInfo().getFormat());
        assertEquals(output.length() - 96L, parsed.getInfo().getVideoOffset());
        assertEquals(16L, parsed.getInfo().getGainMapLength());
    }

    @Test
    public void preservesOriginalXmpAndOnlyUpdatesMicroVideoOffset() throws Exception {
        File directory = Files.createTempDirectory("xiaomi-original-xmp").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File vendorTail = new File(directory, "tail.bin");
        File output = new File(directory, "output.jpg");
        String originalXmp = """
                <x:xmpmeta xmlns:x="adobe:ns:meta/">
                  <rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">
                    <rdf:Description rdf:about=""
                        xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                        xmlns:MiCamera="http://ns.xiaomi.com/photos/1.0/camera/"
                        GCamera:MicroVideoVersion="1"
                        GCamera:MicroVideo="1"
                        GCamera:MicroVideoOffset="4096"
                        GCamera:MicroVideoPresentationTimestampUs="123456"
                        MiCamera:XMPMeta="private-metadata"/>
                  </rdf:RDF>
                </x:xmpmeta>
                """;
        Files.write(staticJpeg.toPath(), buildMotionJpeg(originalXmp));
        byte[] videoBytes = buildMp4(96);
        Files.write(video.toPath(), videoBytes);
        Files.write(vendorTail.toPath(), new byte[]{
                (byte) 0xff, (byte) 0xd8, 1, 2, 3, 4, 5, 6
        });

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo(MotionPhotoFormat.XIAOMI_MICRO_VIDEO, 96L),
                output,
                sha256(videoBytes),
                vendorTail,
                originalXmp
        );

        assertTrue(result.getError(), result.getComposition() != null);
        String outputText = new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8);
        assertTrue(outputText.contains("GCamera:MicroVideoOffset=\"96\""));
        assertTrue(outputText.contains("GCamera:MicroVideoPresentationTimestampUs=\"123456\""));
        assertTrue(outputText.contains("MiCamera:XMPMeta=\"private-metadata\""));
        assertFalse(outputText.contains("GCamera:MicroVideoOffset=\"4096\""));
    }

    @Test
    public void adjustsXiaomiReverseOffsetsWhenVideoLengthChanges() throws Exception {
        File directory = Files.createTempDirectory("xiaomi-reverse-offsets").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File output = new File(directory, "output.jpg");
        String originalXmp = """
                <rdf:Description xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                    xmlns:MiCamera="http://ns.xiaomi.com/photos/1.0/camera/"
                    GCamera:MicroVideoOffset="4096"
                    MiCamera:XMPMeta="&lt;lenswatermark offset=&quot;7369239&quot; length=&quot;27292&quot; /&gt;&lt;subimage offset=&quot;7418250&quot; length=&quot;49011&quot; /&gt;"/>
                """;
        Files.write(staticJpeg.toPath(), buildMotionJpeg(originalXmp));
        byte[] videoBytes = buildMp4(96);
        Files.write(video.toPath(), videoBytes);

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo(MotionPhotoFormat.XIAOMI_MICRO_VIDEO, 4096L),
                output,
                sha256(videoBytes),
                null,
                originalXmp
        );

        assertTrue(result.getError(), result.getComposition() != null);
        String outputText = new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8);
        assertTrue(outputText.contains("GCamera:MicroVideoOffset=\"96\""));
        assertTrue(outputText.contains("lenswatermark offset=&quot;7365239&quot;"));
        assertTrue(outputText.contains("subimage offset=&quot;7414250&quot;"));
        assertFalse(outputText.contains("offset=&quot;7369239&quot;"));
        assertFalse(outputText.contains("offset=&quot;7418250&quot;"));
    }

    @Test
    public void preservesSourceExifSegmentByteForByte() throws Exception {
        File directory = Files.createTempDirectory("xiaomi-source-exif").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File output = new File(directory, "output.jpg");
        String originalXmp = """
                <rdf:Description xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                    xmlns:MiCamera="http://ns.xiaomi.com/photos/1.0/camera/"
                    GCamera:MicroVideoOffset="4096"/>
                """;
        byte[] sourceExif = buildExifSegment(new byte[]{1, 2, 3, 4, 5, 6});
        byte[] renderedExif = buildExifSegment(new byte[]{9, 9, 9, 9, 9, 9});
        Files.write(staticJpeg.toPath(), buildMotionJpeg(originalXmp, renderedExif));
        byte[] videoBytes = buildMp4(96);
        Files.write(video.toPath(), videoBytes);

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo(MotionPhotoFormat.XIAOMI_MICRO_VIDEO, 4096L),
                output,
                sha256(videoBytes),
                null,
                originalXmp,
                sourceExif
        );

        assertTrue(result.getError(), result.getComposition() != null);
        byte[] outputBytes = Files.readAllBytes(output.toPath());
        assertTrue(indexOf(outputBytes, sourceExif) >= 0);
        assertEquals(-1, indexOf(outputBytes, renderedExif));
        assertTrue(indexOf(outputBytes, sourceExif) < indexOf(
                outputBytes,
                "GCamera:MicroVideoOffset=\"96\"".getBytes(StandardCharsets.UTF_8)
        ));
    }

    @Test
    public void normalizesSourceExifOrientationForRenderedCover() throws Exception {
        File directory = Files.createTempDirectory("xiaomi-normalized-exif").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File output = new File(directory, "output.jpg");
        String originalXmp = """
                <rdf:Description xmlns:GCamera="http://ns.google.com/photos/1.0/camera/"
                    xmlns:MiCamera="http://ns.xiaomi.com/photos/1.0/camera/"
                    GCamera:MicroVideoOffset="4096"/>
                """;
        byte[] sourceExif = buildValidExifSegmentWithOrientation6();
        Files.write(staticJpeg.toPath(), buildMotionJpeg(originalXmp, sourceExif, true));
        byte[] videoBytes = buildMp4(96);
        Files.write(video.toPath(), videoBytes);

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo(MotionPhotoFormat.XIAOMI_MICRO_VIDEO, 4096L),
                output,
                sha256(videoBytes),
                null,
                originalXmp,
                sourceExif
        );

        assertTrue(result.getError(), result.getComposition() != null);
        byte[] outputBytes = Files.readAllBytes(output.toPath());
        byte[] rotated = new byte[]{
                0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00,
                0x06, 0x00, 0x00, 0x00
        };
        byte[] upright = new byte[]{
                0x12, 0x01, 0x03, 0x00, 0x01, 0x00, 0x00, 0x00,
                0x01, 0x00, 0x00, 0x00
        };
        assertEquals(-1, indexOf(outputBytes, rotated));
        assertTrue(indexOf(outputBytes, upright) < sourceExif.length);
    }

    @Test
    public void rejectsVideoHashMismatch() throws Exception {
        File directory = Files.createTempDirectory("bad-hash").toFile();
        File staticJpeg = new File(directory, "static.jpg");
        File video = new File(directory, "video.mp4");
        File output = new File(directory, "output.jpg");
        Files.write(staticJpeg.toPath(), buildMotionJpeg(""));
        Files.write(video.toPath(), buildMp4(96));

        MotionPhotoCompositionResult result = MotionPhotoComposer.INSTANCE.compose(
                staticJpeg,
                video,
                sourceInfo(MotionPhotoFormat.GOOGLE_MICRO_VIDEO, 96L),
                output,
                "0000000000000000000000000000000000000000000000000000000000000000"
        );

        assertFalse(output.isFile());
        assertEquals("实况视频校验失败：SHA-256 不一致", result.getError());
    }

    private MotionPhotoInfo sourceInfo(MotionPhotoFormat format, long videoLength) {
        return sourceInfo(format, videoLength, videoLength);
    }

    private MotionPhotoInfo sourceInfo(
            MotionPhotoFormat format,
            long opaqueVideoLength,
            long standardMp4Length
    ) {
        return new MotionPhotoInfo(
                format,
                0L,
                0L,
                opaqueVideoLength,
                "mp42",
                standardMp4Length,
                opaqueVideoLength - standardMp4Length
        );
    }

    private byte[] buildMotionJpeg(String xmp) throws IOException {
        return buildMotionJpeg(xmp, null);
    }

    private byte[] buildMotionJpeg(String xmp, byte[] exifSegment) throws IOException {
        return buildMotionJpeg(xmp, exifSegment, false);
    }

    private byte[] buildMotionJpeg(
            String xmp,
            byte[] exifSegment,
            boolean withSof
    ) throws IOException {
        byte[] xmpPayload = concat(
                "http://ns.adobe.com/xap/1.0/\u0000".getBytes(StandardCharsets.ISO_8859_1),
                xmp.getBytes(StandardCharsets.UTF_8)
        );
        byte[] xmpPrefix = new byte[]{
                (byte) 0xff, (byte) 0xe1,
                (byte) ((xmpPayload.length + 2) >> 8),
                (byte) ((xmpPayload.length + 2) & 0xff)
        };
        byte[] scan = new byte[]{
                (byte) 0xff, (byte) 0xdb, 0x00, 0x04, 0x11, 0x22,
                (byte) 0xff, (byte) 0xda, 0x00, 0x0c,
                0x01, 0x00, 0x00, 0x3f, 0x00, 0x00, 0x00, 0x00
        };
        byte[] entropy = new byte[128];
        for (int index = 0; index < entropy.length; index++) {
            entropy[index] = (byte) (index * 19);
        }
        byte[] xmpSegment = concat(xmpPrefix, xmpPayload);
        byte[] sof = withSof
                ? new byte[]{
                (byte) 0xff, (byte) 0xc0, 0x00, 0x11, 0x08,
                0x00, (byte) 0xc8, 0x00, 0x64, 0x03,
                0x01, 0x22, 0x00, 0x02, 0x22, 0x01, 0x03, 0x22, 0x01
        }
                : new byte[0];
        return concat(
                new byte[]{(byte) 0xff, (byte) 0xd8},
                exifSegment == null ? new byte[0] : exifSegment,
                xmpSegment,
                sof,
                scan,
                entropy,
                new byte[]{(byte) 0xff, (byte) 0xd9}
        );
    }

    private byte[] buildExifSegment(byte[] privateData) {
        byte[] payload = concat("Exif\u0000\u0000".getBytes(StandardCharsets.ISO_8859_1), privateData);
        byte[] result = new byte[payload.length + 4];
        result[0] = (byte) 0xff;
        result[1] = (byte) 0xe1;
        result[2] = (byte) ((payload.length + 2) >> 8);
        result[3] = (byte) ((payload.length + 2) & 0xff);
        System.arraycopy(payload, 0, result, 4, payload.length);
        return result;
    }

    private byte[] buildValidExifSegmentWithOrientation6() {
        byte[] result = new byte[60];
        result[0] = (byte) 0xff;
        result[1] = (byte) 0xe1;
        result[2] = 0x00;
        result[3] = 0x3a;
        result[4] = 'E';
        result[5] = 'x';
        result[6] = 'i';
        result[7] = 'f';
        result[8] = 0;
        result[9] = 0;
        result[10] = 'I';
        result[11] = 'I';
        result[12] = 42;
        result[14] = 8;
        result[18] = 3;

        result[20] = 0x00;
        result[21] = 0x01;
        result[22] = 0x04;
        result[26] = 1;
        result[30] = 100;

        result[32] = 0x01;
        result[33] = 0x01;
        result[34] = 0x04;
        result[38] = 1;
        result[42] = (byte) 200;

        result[44] = 0x12;
        result[45] = 0x01;
        result[46] = 0x03;
        result[50] = 1;
        result[54] = 6;
        return result;
    }

    private int indexOf(byte[] source, byte[] pattern) {
        for (int index = 0; index <= source.length - pattern.length; index++) {
            boolean matched = true;
            for (int offset = 0; offset < pattern.length; offset++) {
                if (source[index + offset] != pattern[offset]) {
                    matched = false;
                    break;
                }
            }
            if (matched) return index;
        }
        return -1;
    }

    private byte[] buildMp4(int length) {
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

    private String sha256(byte[] value) throws Exception {
        StringBuilder result = new StringBuilder();
        for (byte item : MessageDigest.getInstance("SHA-256").digest(value)) {
            result.append(String.format("%02x", item));
        }
        return result.toString();
    }

    private byte[] concat(byte[]... arrays) {
        int length = 0;
        for (byte[] array : arrays) length += array.length;
        byte[] result = new byte[length];
        int position = 0;
        for (byte[] array : arrays) {
            System.arraycopy(array, 0, result, position, array.length);
            position += array.length;
        }
        return result;
    }
}
