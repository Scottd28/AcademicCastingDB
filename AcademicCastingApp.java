import java.sql.*;
import java.util.*;

/**
 * Academic Casting Database Application (CMPT 307)
 *
 * Connects to the MariaDB server via SSH tunnel on localhost:5000:
 *   ssh -i id_ecdsa.cmpt307 -L 5000:localhost:3306 -p 2322 student@cs.westminsteru.edu
 */
public class AcademicCastingApp implements AutoCloseable {

    // TODO: Replace with your actual database name and access token credentials
    private static final String DB_NAME = "ar0613$Casting";
    private static final String DB_USER = "***REMOVED***";
    private static final String DB_PASSWORD = "***REMOVED***";

    // =========================================================================
    // PREPARED SQL STATEMENTS (Strictly matching Academic Casting Database Schema)
    // =========================================================================

    private static final String SQL_LIST_TITLES = """
        SELECT id, name, playType, playwright, lyricist, composer,
               maxCastSize, setType, slot, runtime, intermission, representation
        FROM Title
        ORDER BY slot, name
    """;

    private static final String SQL_CHARACTERS_BY_TITLE = """
        SELECT c.id, c.name, c.roleType, c.gender, c.race, c.vocalRange,
               c.bottomAgeRange, c.topAgeRange, c.description,
               GROUP_CONCAT(sc.skillName ORDER BY sc.skillName SEPARATOR ', ') AS requiredSkills
        FROM `Character` c
        LEFT JOIN CharacterSkill cs ON c.id = cs.characterId
        LEFT JOIN SkillCatalog sc ON cs.skillId = sc.id
        WHERE c.titleId = ?
        GROUP BY c.id
        ORDER BY FIELD(c.roleType, 'Lead', 'Supporting', 'Featured', 'Ensemble'), c.name
    """;

    private static final String SQL_LIST_ALL_CHARACTERS = """
        SELECT c.id, c.name, c.roleType, t.name AS titleName
        FROM `Character` c
        JOIN Title t ON c.titleId = t.id
        ORDER BY t.name, c.name
    """;

    private static final String SQL_GET_CHARACTER_DETAILS = """
        SELECT c.id, c.name, c.description, c.vocalRange, c.topAgeRange,
               c.bottomAgeRange, c.race, c.gender, c.roleType, t.name AS titleName
        FROM `Character` c
        JOIN Title t ON c.titleId = t.id
        WHERE c.id = ?
    """;

    // Strict casting match: matches vocal range, gender, race, overlapping age range,
    // and ensures all CharacterSkills are completed by the Actor.
    private static final String SQL_STRICT_CASTING_MATCH = """
        SELECT a.id, a.firstName, a.lastName, a.bottomAgeRange, a.topAgeRange,
               a.race, a.gender, a.vocalRange
        FROM Actor a
        JOIN `Character` c ON c.id = ?
        WHERE (c.vocalRange IS NULL OR a.vocalRange = c.vocalRange)
          AND (c.gender IS NULL OR a.gender = c.gender)
          AND (c.race IS NULL OR LOWER(a.race) = LOWER(c.race))
          AND (c.bottomAgeRange IS NULL OR a.topAgeRange IS NULL OR a.topAgeRange >= c.bottomAgeRange)
          AND (c.topAgeRange IS NULL OR a.bottomAgeRange IS NULL OR a.bottomAgeRange <= c.topAgeRange)
          AND NOT EXISTS (
              SELECT 1
              FROM CharacterSkill cs
              WHERE cs.characterId = c.id
                AND NOT EXISTS (
                    SELECT 1
                    FROM ActorSkill ask
                    WHERE ask.actorId = a.id
                      AND ask.skillId = cs.skillId
                      AND ask.completed = TRUE
                )
          )
        ORDER BY a.lastName, a.firstName
    """;

    // Flexible casting match: matches vocal range and age overlap, showing how many
    // required skills each actor has completed vs. total required.
    private static final String SQL_FLEXIBLE_CASTING_MATCH = """
        SELECT a.id, a.firstName, a.lastName, a.bottomAgeRange, a.topAgeRange,
               a.race, a.gender, a.vocalRange,
               COUNT(DISTINCT cs.skillId) AS totalReqSkills,
               COUNT(DISTINCT CASE WHEN ask.completed = TRUE THEN cs.skillId END) AS completedReqSkills
        FROM Actor a
        JOIN `Character` c ON c.id = ?
        LEFT JOIN CharacterSkill cs ON cs.characterId = c.id
        LEFT JOIN ActorSkill ask ON ask.actorId = a.id AND ask.skillId = cs.skillId
        WHERE (c.vocalRange IS NULL OR a.vocalRange = c.vocalRange)
          AND (c.bottomAgeRange IS NULL OR a.topAgeRange IS NULL OR a.topAgeRange >= c.bottomAgeRange)
          AND (c.topAgeRange IS NULL OR a.bottomAgeRange IS NULL OR a.bottomAgeRange <= c.topAgeRange)
        GROUP BY a.id
        ORDER BY completedReqSkills DESC, a.lastName, a.firstName
    """;

    private static final String SQL_LIST_ACTORS = """
        SELECT id, firstName, lastName, bottomAgeRange, topAgeRange, race, gender, vocalRange
        FROM Actor
        ORDER BY lastName, firstName
    """;

    private static final String SQL_ACTOR_SKILLS = """
        SELECT sc.id, sc.skillName, ask.completed
        FROM ActorSkill ask
        JOIN SkillCatalog sc ON ask.skillId = sc.id
        WHERE ask.actorId = ?
        ORDER BY ask.completed DESC, sc.skillName
    """;

    private static final String SQL_ACTOR_RESUME = """
        SELECT c.name AS characterName, c.roleType, t.name AS titleName, t.playType
        FROM Resume r
        JOIN `Character` c ON r.characterId = c.id
        JOIN Title t ON c.titleId = t.id
        WHERE r.actorId = ?
        ORDER BY t.name, c.name
    """;

    private static final String SQL_ADD_ACTOR = """
        INSERT INTO Actor (firstName, lastName, topAgeRange, bottomAgeRange, race, gender, vocalRange)
        VALUES (?, ?, ?, ?, ?, ?, ?)
    """;

    private static final String SQL_ADD_TITLE = """
        INSERT INTO Title (name, playType, playwright, lyricist, composer, maxCastSize, setType, slot, runtime, intermission, representation)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    """;

    private static final String SQL_ADD_CHARACTER = """
        INSERT INTO `Character` (name, description, vocalRange, topAgeRange, bottomAgeRange, race, gender, roleType, titleId)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
    """;

    private static final String SQL_LIST_SKILLS = """
        SELECT id, skillName, skillDescription
        FROM SkillCatalog
        ORDER BY id
    """;

    private static final String SQL_ADD_CHARACTER_SKILL = """
        INSERT IGNORE INTO CharacterSkill (characterId, skillId)
        VALUES (?, ?)
    """;

    private static final String SQL_UPSERT_ACTOR_SKILL = """
        INSERT INTO ActorSkill (actorId, skillId, completed)
        VALUES (?, ?, ?)
        ON DUPLICATE KEY UPDATE completed = VALUES(completed)
    """;

    private static final String SQL_ADD_RESUME_CREDIT = """
        INSERT IGNORE INTO Resume (actorId, characterId)
        VALUES (?, ?)
    """;

    // PreparedStatement fields
    private PreparedStatement listTitlesStmt;
    private PreparedStatement charsByTitleStmt;
    private PreparedStatement listAllCharsStmt;
    private PreparedStatement getCharDetailsStmt;
    private PreparedStatement strictMatchStmt;
    private PreparedStatement flexMatchStmt;
    private PreparedStatement listActorsStmt;
    private PreparedStatement actorSkillsStmt;
    private PreparedStatement actorResumeStmt;
    private PreparedStatement addActorStmt;
    private PreparedStatement addTitleStmt;
    private PreparedStatement addCharStmt;
    private PreparedStatement listSkillsStmt;
    private PreparedStatement addCharSkillStmt;
    private PreparedStatement upsertActorSkillStmt;
    private PreparedStatement addResumeStmt;

    private final String dbHost;
    private final int dbPort;
    private final String dbName;
    private final String dbUser;
    private final String dbPassword;
    private Connection connection;

    public AcademicCastingApp(String dbHost, int dbPort, String dbName,
                              String dbUser, String dbPassword) throws SQLException {
        this.dbHost = dbHost;
        this.dbPort = dbPort;
        this.dbName = dbName;
        this.dbUser = dbUser;
        this.dbPassword = dbPassword;
        connect();
    }

    private void connect() throws SQLException {
        final String url = String.format("jdbc:mariadb://%s:%d/%s?user=%s&password=%s",
                dbHost, dbPort, dbName, dbUser, dbPassword);

        this.connection = DriverManager.getConnection(url);

        this.listTitlesStmt = connection.prepareStatement(SQL_LIST_TITLES);
        this.charsByTitleStmt = connection.prepareStatement(SQL_CHARACTERS_BY_TITLE);
        this.listAllCharsStmt = connection.prepareStatement(SQL_LIST_ALL_CHARACTERS);
        this.getCharDetailsStmt = connection.prepareStatement(SQL_GET_CHARACTER_DETAILS);
        this.strictMatchStmt = connection.prepareStatement(SQL_STRICT_CASTING_MATCH);
        this.flexMatchStmt = connection.prepareStatement(SQL_FLEXIBLE_CASTING_MATCH);
        this.listActorsStmt = connection.prepareStatement(SQL_LIST_ACTORS);
        this.actorSkillsStmt = connection.prepareStatement(SQL_ACTOR_SKILLS);
        this.actorResumeStmt = connection.prepareStatement(SQL_ACTOR_RESUME);
        this.addActorStmt = connection.prepareStatement(SQL_ADD_ACTOR, Statement.RETURN_GENERATED_KEYS);
        this.addTitleStmt = connection.prepareStatement(SQL_ADD_TITLE, Statement.RETURN_GENERATED_KEYS);
        this.addCharStmt = connection.prepareStatement(SQL_ADD_CHARACTER, Statement.RETURN_GENERATED_KEYS);
        this.listSkillsStmt = connection.prepareStatement(SQL_LIST_SKILLS);
        this.addCharSkillStmt = connection.prepareStatement(SQL_ADD_CHARACTER_SKILL);
        this.upsertActorSkillStmt = connection.prepareStatement(SQL_UPSERT_ACTOR_SKILL);
        this.addResumeStmt = connection.prepareStatement(SQL_ADD_RESUME_CREDIT);
    }

    public void runApp() throws SQLException {
        Scanner in = new Scanner(System.in);
        System.out.println("====================================================");
        System.out.println("       ACADEMIC CASTING DATABASE MANAGER (ACD)      ");
        System.out.println("====================================================");

        while (true) {
            System.out.println("\nMain Menu:");
            System.out.println("  1. Browse Productions (Titles) & Character Breakdowns");
            System.out.println("  2. Casting Matcher (Find Best-Fit Actors for a Character)");
            System.out.println("  3. Browse Actors, Skills & Resumes");
            System.out.println("  4. Add a New Actor");
            System.out.println("  5. Add a New Production (Title)");
            System.out.println("  6. Add a New Character to a Production");
            System.out.println("  7. Update Actor Skill Status (Completed / In-Progress)");
            System.out.println("  8. Record Role on Actor Resume");
            System.out.println("  0. Exit");
            System.out.print("Choose an option: ");

            String choice = in.nextLine().trim();
            if (choice.equals("0") || choice.equalsIgnoreCase("exit") || choice.isBlank()) {
                System.out.println("Goodbye!");
                break;
            }

            try {
                switch (choice) {
                    case "1" -> browseProductions(in);
                    case "2" -> runCastingMatcher(in);
                    case "3" -> browseActors(in);
                    case "4" -> addActorWorkflow(in);
                    case "5" -> addTitleWorkflow(in);
                    case "6" -> addCharacterWorkflow(in);
                    case "7" -> updateActorSkillWorkflow(in);
                    case "8" -> addResumeWorkflow(in);
                    default -> System.out.println("Invalid option. Please enter 0-8.");
                }
            } catch (NumberFormatException e) {
                System.out.println("Invalid numeric input. Returning to main menu.");
            }
        }
    }

    // -------------------------------------------------------------------------
    // 1. BROWSE PRODUCTIONS & CHARACTERS
    // -------------------------------------------------------------------------
    private void browseProductions(Scanner in) throws SQLException {
        System.out.println("\n--- Productions in Season ---");
        try (ResultSet rs = listTitlesStmt.executeQuery()) {
            while (rs.next()) {
                int id = rs.getInt("id");
                String name = rs.getString("name");
                String type = rs.getString("playType");
                String playwright = rs.getString("playwright");
                int slot = rs.getInt("slot");
                int runtime = rs.getInt("runtime");
                int castSize = rs.getInt("maxCastSize");
                String setType = rs.getString("setType");
                String rep = rs.getString("representation");

                System.out.printf("[%d] %s (%s) | Slot %d | %d min | Max Cast: %d | Set: %s%n",
                        id, name, type, slot, runtime, castSize, setType);
                System.out.printf("    Playwright: %s | Representation Notes: %s%n", playwright, rep);
            }
        }

        System.out.print("\nEnter a Title ID to view its characters (or press Enter to go back): ");
        String input = in.nextLine().trim();
        if (input.isBlank()) return;

        int titleId = Integer.parseInt(input);
        charsByTitleStmt.setInt(1, titleId);
        try (ResultSet rs = charsByTitleStmt.executeQuery()) {
            System.out.println("\n--- Character Breakdown ---");
            boolean found = false;
            while (rs.next()) {
                found = true;
                String ageStr = formatAgeRange(
                        (Integer) rs.getObject("bottomAgeRange"),
                        (Integer) rs.getObject("topAgeRange"));
                String skills = rs.getString("requiredSkills");

                System.out.printf("[%d] %s (%s) | Vocal: %s | Age: %s | Gender: %s | Race: %s%n",
                        rs.getInt("id"),
                        rs.getString("name"),
                        rs.getString("roleType"),
                        nullToAny(rs.getString("vocalRange")),
                        ageStr,
                        nullToAny(rs.getString("gender")),
                        nullToAny(rs.getString("race")));
                System.out.printf("    Required Skills: %s%n", (skills != null ? skills : "None"));
                if (rs.getString("description") != null) {
                    System.out.printf("    Description: %s%n", rs.getString("description"));
                }
            }
            if (!found) {
                System.out.println("No characters found for Title ID " + titleId + ".");
            }
        }
    }

    // -------------------------------------------------------------------------
    // 2. SMART CASTING MATCHER
    // -------------------------------------------------------------------------
    private void runCastingMatcher(Scanner in) throws SQLException {
        System.out.println("\n--- Available Characters ---");
        try (ResultSet rs = listAllCharsStmt.executeQuery()) {
            while (rs.next()) {
                System.out.printf("[%d] %s (%s) — %s%n",
                        rs.getInt("id"),
                        rs.getString("name"),
                        rs.getString("roleType"),
                        rs.getString("titleName"));
            }
        }

        System.out.print("\nEnter Character ID to cast: ");
        String input = in.nextLine().trim();
        if (input.isBlank()) return;
        int charId = Integer.parseInt(input);

        getCharDetailsStmt.setInt(1, charId);
        try (ResultSet rs = getCharDetailsStmt.executeQuery()) {
            if (!rs.next()) {
                System.out.println("Character ID not found.");
                return;
            }
            System.out.printf("\nTarget Role: %s (%s) in '%s'%n",
                    rs.getString("name"), rs.getString("roleType"), rs.getString("titleName"));
            System.out.printf("Requirements -> Vocal: %s | Age: %s | Gender: %s | Race: %s%n",
                    nullToAny(rs.getString("vocalRange")),
                    formatAgeRange((Integer) rs.getObject("bottomAgeRange"), (Integer) rs.getObject("topAgeRange")),
                    nullToAny(rs.getString("gender")),
                    nullToAny(rs.getString("race")));
        }

        System.out.println("\n--- Strict Matches (All Demographic, Vocal & Completed Skill Criteria) ---");
        strictMatchStmt.setInt(1, charId);
        boolean anyStrict = false;
        try (ResultSet rs = strictMatchStmt.executeQuery()) {
            while (rs.next()) {
                anyStrict = true;
                System.out.printf("  * [%d] %s %s | Vocal: %s | Age: %s | Gender: %s | Race: %s%n",
                        rs.getInt("id"),
                        rs.getString("firstName"),
                        rs.getString("lastName"),
                        rs.getString("vocalRange"),
                        formatAgeRange((Integer) rs.getObject("bottomAgeRange"), (Integer) rs.getObject("topAgeRange")),
                        nullToAny(rs.getString("gender")),
                        nullToAny(rs.getString("race")));
            }
        }
        if (!anyStrict) {
            System.out.println("  (No actors met 100% of strict requirements.)");
        }

        System.out.print("\nShow flexible matches (matched by Vocal Range & Age, ranked by Skill completion)? (y/n): ");
        if (in.nextLine().trim().equalsIgnoreCase("y")) {
            System.out.println("\n--- Flexible Matches ---");
            flexMatchStmt.setInt(1, charId);
            try (ResultSet rs = flexMatchStmt.executeQuery()) {
                boolean anyFlex = false;
                while (rs.next()) {
                    anyFlex = true;
                    System.out.printf("  * [%d] %s %s | Vocal: %s | Age: %s | Gender: %s | Race: %s | Skills Met: %d/%d%n",
                            rs.getInt("id"),
                            rs.getString("firstName"),
                            rs.getString("lastName"),
                            rs.getString("vocalRange"),
                            formatAgeRange((Integer) rs.getObject("bottomAgeRange"), (Integer) rs.getObject("topAgeRange")),
                            nullToAny(rs.getString("gender")),
                            nullToAny(rs.getString("race")),
                            rs.getInt("completedReqSkills"),
                            rs.getInt("totalReqSkills"));
                }
                if (!anyFlex) {
                    System.out.println("  (No flexible matches found.)");
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 3. BROWSE ACTORS, SKILLS & RESUMES
    // -------------------------------------------------------------------------
    private void browseActors(Scanner in) throws SQLException {
        System.out.println("\n--- Actor Roster ---");
        try (ResultSet rs = listActorsStmt.executeQuery()) {
            while (rs.next()) {
                System.out.printf("[%d] %s %s | Vocal: %s | Age: %s | Gender: %s | Race: %s%n",
                        rs.getInt("id"),
                        rs.getString("firstName"),
                        rs.getString("lastName"),
                        rs.getString("vocalRange"),
                        formatAgeRange((Integer) rs.getObject("bottomAgeRange"), (Integer) rs.getObject("topAgeRange")),
                        nullToAny(rs.getString("gender")),
                        nullToAny(rs.getString("race")));
            }
        }

        System.out.print("\nEnter Actor ID to inspect Skills & Resume (or press Enter to go back): ");
        String input = in.nextLine().trim();
        if (input.isBlank()) return;
        int actorId = Integer.parseInt(input);

        actorSkillsStmt.setInt(1, actorId);
        System.out.println("\n--- Skills ---");
        try (ResultSet rs = actorSkillsStmt.executeQuery()) {
            boolean hasSkills = false;
            while (rs.next()) {
                hasSkills = true;
                String status = rs.getBoolean("completed") ? "[COMPLETED]" : "[IN PROGRESS]";
                System.out.printf("  %s %s (Skill ID: %d)%n",
                        status, rs.getString("skillName"), rs.getInt("id"));
            }
            if (!hasSkills) System.out.println("  No skills recorded.");
        }

        actorResumeStmt.setInt(1, actorId);
        System.out.println("\n--- Performance Resume ---");
        try (ResultSet rs = actorResumeStmt.executeQuery()) {
            boolean hasCredits = false;
            while (rs.next()) {
                hasCredits = true;
                System.out.printf("  * %s (%s) — %s [%s]%n",
                        rs.getString("characterName"),
                        rs.getString("roleType"),
                        rs.getString("titleName"),
                        rs.getString("playType"));
            }
            if (!hasCredits) System.out.println("  No resume credits recorded.");
        }
    }

    // -------------------------------------------------------------------------
    // 4. ADD NEW ACTOR
    // -------------------------------------------------------------------------
    private void addActorWorkflow(Scanner in) throws SQLException {
        System.out.println("\n--- Add New Actor ---");
        System.out.print("First Name: ");
        String first = in.nextLine().trim();
        System.out.print("Last Name: ");
        String last = in.nextLine().trim();

        Integer bottomAge = promptNullableInt(in, "Bottom Age Range (or Enter to skip): ");
        Integer topAge = promptNullableInt(in, "Top Age Range (or Enter to skip): ");

        System.out.print("Race (or Enter to skip): ");
        String race = emptyToNull(in.nextLine().trim());

        String gender = promptEnum(in, "Gender", List.of("Male", "Female", "Non-Binary", "Other"), true);
        String vocalRange = promptEnum(in, "Vocal Range",
                List.of("Soprano", "Mezzo-Soprano", "Alto", "Tenor", "Baritone", "Bass"), false);

        addActorStmt.setString(1, first);
        addActorStmt.setString(2, last);
        setNullableInt(addActorStmt, 3, topAge);
        setNullableInt(addActorStmt, 4, bottomAge);
        addActorStmt.setString(5, race);
        addActorStmt.setString(6, gender);
        addActorStmt.setString(7, vocalRange);

        addActorStmt.executeUpdate();
        try (ResultSet keys = addActorStmt.getGeneratedKeys()) {
            if (keys.next()) {
                System.out.println("Successfully added Actor #" + keys.getInt(1) + ": " + first + " " + last);
            }
        }
    }

    // -------------------------------------------------------------------------
    // 5. ADD NEW TITLE
    // -------------------------------------------------------------------------
    private void addTitleWorkflow(Scanner in) throws SQLException {
        System.out.println("\n--- Add New Production (Title) ---");
        System.out.print("Title Name: ");
        String name = in.nextLine().trim();
        String playType = promptEnum(in, "Play Type", List.of("Play", "Musical", "Opera", "Revue", "Other"), false);
        System.out.print("Playwright: ");
        String playwright = in.nextLine().trim();
        System.out.print("Lyricist (or Enter for none): ");
        String lyricist = emptyToNull(in.nextLine().trim());
        System.out.print("Composer (or Enter for none): ");
        String composer = emptyToNull(in.nextLine().trim());

        System.out.print("Max Cast Size: ");
        int maxCast = Integer.parseInt(in.nextLine().trim());
        String setType = promptEnum(in, "Set Type", List.of("Emblematic", "Realistic", "Found Space"), false);
        System.out.print("Season Slot Number (integer): ");
        int slot = Integer.parseInt(in.nextLine().trim());
        System.out.print("Runtime in minutes: ");
        int runtime = Integer.parseInt(in.nextLine().trim());

        System.out.print("Has Intermission? (y/n/skip): ");
        String interStr = in.nextLine().trim().toLowerCase();
        Boolean intermission = interStr.equals("y") ? Boolean.TRUE : (interStr.equals("n") ? Boolean.FALSE : null);

        System.out.print("Representation Notes (required): ");
        String rep = in.nextLine().trim();

        addTitleStmt.setString(1, name);
        addTitleStmt.setString(2, playType);
        addTitleStmt.setString(3, playwright);
        addTitleStmt.setString(4, lyricist);
        addTitleStmt.setString(5, composer);
        addTitleStmt.setInt(6, maxCast);
        addTitleStmt.setString(7, setType);
        addTitleStmt.setInt(8, slot);
        addTitleStmt.setInt(9, runtime);
        if (intermission == null) {
            addTitleStmt.setNull(10, Types.BOOLEAN);
        } else {
            addTitleStmt.setBoolean(10, intermission);
        }
        addTitleStmt.setString(11, rep);

        addTitleStmt.executeUpdate();
        try (ResultSet keys = addTitleStmt.getGeneratedKeys()) {
            if (keys.next()) {
                System.out.println("Successfully added Title #" + keys.getInt(1) + ": " + name);
            }
        }
    }

    // -------------------------------------------------------------------------
    // 6. ADD NEW CHARACTER (AND REQUIRED SKILLS)
    // -------------------------------------------------------------------------
    private void addCharacterWorkflow(Scanner in) throws SQLException {
        System.out.println("\n--- Add New Character ---");
        System.out.print("Title ID this character belongs to: ");
        int titleId = Integer.parseInt(in.nextLine().trim());
        System.out.print("Character Name: ");
        String name = in.nextLine().trim();
        System.out.print("Description (or Enter to skip): ");
        String desc = emptyToNull(in.nextLine().trim());

        String vocalRange = promptEnum(in, "Vocal Range",
                List.of("Soprano", "Mezzo-Soprano", "Alto", "Tenor", "Baritone", "Bass"), true);
        Integer bottomAge = promptNullableInt(in, "Bottom Age Range (or Enter for any): ");
        Integer topAge = promptNullableInt(in, "Top Age Range (or Enter for any): ");
        System.out.print("Race (or Enter for open casting): ");
        String race = emptyToNull(in.nextLine().trim());
        String gender = promptEnum(in, "Gender", List.of("Male", "Female", "Non-Binary", "Other"), true);
        String roleType = promptEnum(in, "Role Type", List.of("Lead", "Supporting", "Featured", "Ensemble"), false);

        addCharStmt.setString(1, name);
        addCharStmt.setString(2, desc);
        addCharStmt.setString(3, vocalRange);
        setNullableInt(addCharStmt, 4, topAge);
        setNullableInt(addCharStmt, 5, bottomAge);
        addCharStmt.setString(6, race);
        addCharStmt.setString(7, gender);
        addCharStmt.setString(8, roleType);
        addCharStmt.setInt(9, titleId);

        addCharStmt.executeUpdate();
        int newCharId;
        try (ResultSet keys = addCharStmt.getGeneratedKeys()) {
            keys.next();
            newCharId = keys.getInt(1);
        }
        System.out.println("Added Character #" + newCharId + ": " + name);

        printSkillCatalog();
        System.out.print("Enter comma-separated Skill IDs required for this role (or Enter for none): ");
        String skillLine = in.nextLine().trim();
        if (!skillLine.isBlank()) {
            for (String token : skillLine.split(",")) {
                int skillId = Integer.parseInt(token.trim());
                addCharSkillStmt.setInt(1, newCharId);
                addCharSkillStmt.setInt(2, skillId);
                addCharSkillStmt.executeUpdate();
            }
            System.out.println("Assigned required skills to " + name + ".");
        }
    }

    // -------------------------------------------------------------------------
    // 7. UPDATE ACTOR SKILL
    // -------------------------------------------------------------------------
    private void updateActorSkillWorkflow(Scanner in) throws SQLException {
        System.out.print("\nEnter Actor ID: ");
        int actorId = Integer.parseInt(in.nextLine().trim());
        printSkillCatalog();
        System.out.print("Enter Skill ID: ");
        int skillId = Integer.parseInt(in.nextLine().trim());
        System.out.print("Mark as completed? (y/n): ");
        boolean completed = in.nextLine().trim().equalsIgnoreCase("y");

        upsertActorSkillStmt.setInt(1, actorId);
        upsertActorSkillStmt.setInt(2, skillId);
        upsertActorSkillStmt.setBoolean(3, completed);
        upsertActorSkillStmt.executeUpdate();

        System.out.println("Updated Actor #" + actorId + " Skill #" + skillId + " -> completed=" + completed);
    }

    // -------------------------------------------------------------------------
    // 8. ADD RESUME CREDIT
    // -------------------------------------------------------------------------
    private void addResumeWorkflow(Scanner in) throws SQLException {
        System.out.print("\nEnter Actor ID: ");
        int actorId = Integer.parseInt(in.nextLine().trim());
        System.out.print("Enter Character ID performed/cast: ");
        int charId = Integer.parseInt(in.nextLine().trim());

        addResumeStmt.setInt(1, actorId);
        addResumeStmt.setInt(2, charId);
        int rows = addResumeStmt.executeUpdate();
        if (rows > 0) {
            System.out.println("Added Character #" + charId + " to Actor #" + actorId + "'s Resume.");
        } else {
            System.out.println("This credit already exists on Actor #" + actorId + "'s Resume.");
        }
    }

    // -------------------------------------------------------------------------
    // HELPER METHODS
    // -------------------------------------------------------------------------
    private void printSkillCatalog() throws SQLException {
        System.out.println("\n--- Skill Catalog ---");
        try (ResultSet rs = listSkillsStmt.executeQuery()) {
            while (rs.next()) {
                System.out.printf("  [%d] %s — %s%n",
                        rs.getInt("id"),
                        rs.getString("skillName"),
                        rs.getString("skillDescription"));
            }
        }
    }

    private static String promptEnum(Scanner in, String label, List<String> allowed, boolean allowNull) {
        while (true) {
            System.out.printf("%s %s%s: ", label, allowed, allowNull ? " (or Enter to skip)" : "");
            String input = in.nextLine().trim();
            if (allowNull && input.isBlank()) return null;
            for (String option : allowed) {
                if (option.equalsIgnoreCase(input)) return option;
            }
            System.out.println("Invalid choice. Please choose one of: " + allowed);
        }
    }

    private static Integer promptNullableInt(Scanner in, String prompt) {
        System.out.print(prompt);
        String s = in.nextLine().trim();
        return s.isBlank() ? null : Integer.parseInt(s);
    }

    private static void setNullableInt(PreparedStatement stmt, int idx, Integer val) throws SQLException {
        if (val == null) stmt.setNull(idx, Types.INTEGER);
        else stmt.setInt(idx, val);
    }

    private static String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    private static String nullToAny(String s) {
        return (s == null || s.isBlank()) ? "Open/Any" : s;
    }

    private static String formatAgeRange(Integer bottom, Integer top) {
        if (bottom == null && top == null) return "Any";
        if (bottom != null && top != null) return bottom + "-" + top;
        if (bottom != null) return bottom + "+";
        return "Up to " + top;
    }

    @Override
    public void close() throws SQLException {
        if (connection != null && !connection.isClosed()) {
            connection.close();
        }
    }

    // -------------------------------------------------------------------------
    // MAIN & CLI ARGUMENT HANDLING (Matches CMPT 307 Template)
    // -------------------------------------------------------------------------
    public static void main(String... args) {
        Map<String, String> params = new HashMap<>(Map.of(
                "dbname", DB_NAME,
                "user", DB_USER,
                "password", DB_PASSWORD
        ));

        boolean printHelp = false;

        for (int i = 0; i < args.length && !printHelp; ++i) {
            String arg = args[i];
            boolean isLast = (i + 1 == args.length);

            switch (arg) {
                case "-h", "-help" -> printHelp = true;
                case "-dbname", "-user", "-password" -> {
                    if (isLast) printHelp = true;
                    else params.put(arg.substring(1), args[++i]);
                }
                default -> {
                    System.err.println("Unrecognized option: " + arg);
                    printHelp = true;
                }
            }
        }

        if (printHelp) {
            printHelp();
            return;
        }

        try (AcademicCastingApp app = new AcademicCastingApp(
                "localhost", 5000, params.get("dbname"),
                params.get("user"), params.get("password"))) {
            try {
                app.runApp();
            } catch (SQLException ex) {
                System.err.println("\n\n=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-");
                System.err.println("SQL error when running database app!\n");
                ex.printStackTrace();
                System.err.println("\n\n=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-=-");
            }
        } catch (SQLException ex) {
            System.err.println("Error communicating with the database (see full message below).");
            ex.printStackTrace();
            System.err.println("\nParameters used to connect to the database:");
            System.err.printf("\tDatabase name: %s\n\tUser: %s\n\tPassword: %s\n\n",
                    params.get("dbname"), params.get("user"), params.get("password"));
            System.err.println("(Is the MariaDB/MySQL connector .jar in the CLASSPATH?)");
            System.err.println("(Is your SSH tunnel open on port 5000?)");
        }
    }

    private static void printHelp() {
        System.out.println("Accepted command-line arguments:");
        System.out.println();
        System.out.println("\t-help, -h          display this help text");
        System.out.println("\t-dbname <text>     override name of database to connect to");
        System.out.printf("\t                   (default: %s)\n", DB_NAME);
        System.out.println("\t-user <text>       override database user");
        System.out.printf("\t                   (default: %s)\n", DB_USER);
        System.out.println("\t-password <text>   override database password");
        System.out.println();
    }
}