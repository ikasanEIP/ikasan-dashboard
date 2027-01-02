package org.ikasan.designer.model;

import org.json.JSONObject;

import java.util.List;
import java.util.Optional;

public class Figure {
    private String identifier;
    private int x;
    private int y;
    private int width;
    private int height;
    private String type;
    private String attributes;
    private JSONObject attributesObject;
    private UserData userData;
    private List<String> members;

    public String getIdentifier() {
        return identifier;
    }

    public void setIdentifier(String identifier) {
        this.identifier = identifier;
    }

    public int getX() {
        return x;
    }

    public void setX(int x) {
        this.x = x;
    }

    public int getY() {
        return y;
    }

    public void setY(int y) {
        this.y = y;
    }

    public int getWidth() {
        return width;
    }

    public void setWidth(int width) {
        this.width = width;
    }

    public int getHeight() {
        return height;
    }

    public void setHeight(int height) {
        this.height = height;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getAttributes() {
        return attributes;
    }

    public void setAttributes(String attributes) {
        this.attributes = attributes;
    }

    public String getAttributeStringValue(String name) {
        if(this.attributesObject == null){
            this.attributesObject = new JSONObject(this.attributes);
        }
        return this.attributesObject.getString(name);
    }

    /**
     * Get the value of an attribute the figure may not have.
     */
    public Optional<String> findAttributeStringValue(String name) {
        if(this.attributesObject == null){
            this.attributesObject = new JSONObject(this.attributes);
        }
        return this.attributesObject.isNull(name) ? Optional.empty() : Optional.of(this.attributesObject.getString(name));
    }

    public Number getAttributeNumberValue(String name) {
        if(this.attributesObject == null){
            this.attributesObject = new JSONObject(this.attributes);
        }
        return this.attributesObject.getNumber(name);
    }

    /**
     * Get the value of a numeric attribute the figure may not have.
     */
    public Optional<Number> findAttributeNumberValue(String name) {
        if(this.attributesObject == null){
            this.attributesObject = new JSONObject(this.attributes);
        }
        return this.attributesObject.isNull(name) ? Optional.empty() : Optional.of(this.attributesObject.getNumber(name));
    }

    /**
     * Get the identifiers of the figures in this one, when it is a group such as an icon and its label.
     */
    public List<String> getMembers() {
        return members == null ? List.of() : members;
    }

    public void setMembers(List<String> members) {
        this.members = members;
    }

    public UserData getUserData() {
        return userData;
    }

    public void setUserData(UserData userData) {
        this.userData = userData;
    }

    @Override
    public String toString() {
        final StringBuffer sb = new StringBuffer("Figure{");
        sb.append("identifier='").append(identifier).append('\'');
        sb.append(", x=").append(x);
        sb.append(", y=").append(y);
        sb.append(", width=").append(width);
        sb.append(", height=").append(height);
        sb.append(", type='").append(type).append('\'');
        sb.append(", attributes='").append(attributes).append('\'');
        sb.append('}');
        return sb.toString();
    }
}
