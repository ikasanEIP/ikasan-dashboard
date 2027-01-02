package org.ikasan.dashboard.ui.visualisation.actions;

import org.ikasan.designer.model.StoredDiagram;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * What the designer has to know of a business stream in the store.
 */
public final class StoredBusinessStreams
{
    private StoredBusinessStreams()
    {
    }

    /**
     * Describe a business stream to the designer. Its version is made from its content, as neither store has one, so a
     * stream that was saved again without a change is still the same version.
     */
    public static StoredDiagram describe(BusinessStreamMetaData<?> businessStream)
    {
        return new StoredDiagram(businessStream.getId(), businessStream.getName(), businessStream.getDescription(),
            version(businessStream));
    }

    private static String version(BusinessStreamMetaData<?> businessStream)
    {
        String content = String.join("\0", String.valueOf(businessStream.getName()), String.valueOf(businessStream.getDescription()),
            String.valueOf(businessStream.getJson()));
        try
        {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
        }
        catch (NoSuchAlgorithmException e)
        {
            // every Java runtime has it
            throw new IllegalStateException(e);
        }
    }
}
