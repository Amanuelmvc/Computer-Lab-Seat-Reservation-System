public abstract class User {
    private final String id;
    private final String name;
    private final String credentialHash;

    protected User(String id, String name, String credentialHash) {
        this.id = id;
        this.name = name;
        this.credentialHash = credentialHash;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    String getCredentialHash() {
        return credentialHash;
    }

    public abstract String getRole();
}