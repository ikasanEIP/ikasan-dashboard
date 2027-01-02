package org.ikasan.designer.pallet;

public class DesignerItemIdentifier {
    public static final String NOT_APPLICABLE = "NOT_APPLICABLE";

    String type;
    String name;
    String uuid;

    public DesignerItemIdentifier(String type, String name, String uuid) {
        this.type = type;
        this.name = name;
        this.uuid = uuid;
    }

    public String getType() {
        return type;
    }

    public String getName() {
        return name;
    }

    public String getUuid() {
        return uuid;
    }

    @Override
    public String toString() {
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append(this.getType()).append(":");
        stringBuilder.append(this.getName()).append(":");
        stringBuilder.append(this.getUuid());

        return stringBuilder.toString();
    }

    /**
     * Read an identifier written by {@link #toString()}. The name can have colons, as that of a queue often does.
     *
     * @throws IllegalArgumentException when the text is not a type, a name and a uuid
     */
    public static DesignerItemIdentifier getIdentifier(String compositeIdentifierString) {
        int endOfType = compositeIdentifierString.indexOf(':');
        int endOfName = compositeIdentifierString.lastIndexOf(':');

        if(endOfType < 1 || endOfName <= endOfType + 1 || endOfName == compositeIdentifierString.length() - 1) {
            throw new IllegalArgumentException("The composite identifier does not contain enough tokens!");
        }

        return new DesignerItemIdentifier(compositeIdentifierString.substring(0, endOfType),
            compositeIdentifierString.substring(endOfType + 1, endOfName), compositeIdentifierString.substring(endOfName + 1));
    }
}
