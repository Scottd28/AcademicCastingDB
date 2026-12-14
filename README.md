 <div align="center">

# Academic Casting Database Manager

**A relational database and Java application for managing theatrical productions, character breakdowns, and actor casting.**

![Java](https://img.shields.io/badge/Java-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![MariaDB](https://img.shields.io/badge/MariaDB-003545?style=flat-square&logo=mariadb&logoColor=white)
![SQL](https://img.shields.io/badge/Database-SQL-blue?style=flat-square)

</div>

---

## Overview

An academic database project developed for CMPT 307, designed to organize theatrical productions, character requirements, and actor information within a relational database.

The project combines a MariaDB database with a Java command-line application, allowing users to manage production information, track actor skills and performance credits, and identify potential casting matches based on character requirements.

## Database Design

The database consists of seven interconnected tables, designed around the relationships between theatrical productions, characters, actors, and their respective skills and performance histories.

### Entity Relationship Diagram (ERD)

<!-- Replace with your hand-drawn ERD -->
<div align="center">

<img src="docs/erd.png" alt="Academic Casting Database Entity Relationship Diagram" width="850" />

*Entity relationship diagram illustrating the database structure and relationships.*

</div>

### Relational Schema

<!-- Replace with your hand-drawn relational schema -->
<div align="center">

<img src="docs/relational-schema.png" alt="Academic Casting Database Relational Schema" width="850" />

*Relational schema showing tables, attributes, primary keys, and foreign keys.*

</div>

### Database Tables

| Table | Purpose |
|:---|:---|
| `Title` | Theatrical productions and production information |
| `Character` | Character descriptions, casting requirements, and role types |
| `Actor` | Actor profiles, demographic information, and vocal ranges |
| `SkillCatalog` | Central catalog of theatrical skills |
| `CharacterSkill` | Required skills associated with individual characters |
| `ActorSkill` | Actor skills and their completion status |
| `Resume` | Relationships between actors and their performance credits |

## Features

- **Production Management** — Browse productions, including playwrights, production types, runtime, cast size, and other production details.
- **Character Breakdowns** — View character descriptions, role classifications, age ranges, vocal requirements, and required skills.
- **Actor Profiles** — Manage actor information, including vocal range, age range, gender, and race.
- **Skill Tracking** — Maintain a shared skill catalog and track individual actor proficiency and completed skills.
- **Casting Matcher** — Identify potential actors for individual characters using configurable matching criteria.
- **Performance Resumes** — Track an actor's previous roles and associated productions.

## Casting Matcher

The casting matcher offers two approaches to identifying potential actors for a character.

| Matching Mode | Criteria |
|:---|:---|
| **Strict Matching** | Matches vocal range, gender, race, overlapping age range, and all required completed skills. |
| **Flexible Matching** | Matches vocal range and overlapping age range, then ranks actors by completed required skills. |

Strict matching identifies actors who satisfy every specified requirement, while flexible matching provides a broader selection of candidates based on skill completion.

## Application

The Java application provides an interactive command-line interface for working with the database.

| Option | Function |
|:---|:---|
| 1 | Browse productions and character breakdowns |
| 2 | Run the casting matcher |
| 3 | Browse actors, skills, and resumes |
| 4 | Add a new actor |
| 5 | Add a new production |
| 6 | Add a character to a production |
| 7 | Update actor skill status |
| 8 | Record a performance credit |

## Technologies

- **Java** — Application logic, database connectivity, and user interaction.
- **MariaDB** — Relational database management.
- **SQL** — Database creation, relationships, queries, and data manipulation.
- **JDBC** — Java-to-database connectivity.
- **Prepared Statements** — Parameterized database queries and updates.
- **SSH Tunneling** — Secure connection to the university-hosted database server.

## Getting Started

**Requirements:**
- JDK 17 or later.
- MariaDB database.
- MariaDB JDBC driver.
- Access to the configured database server and SSH tunnel.

### Database Setup

Import the provided SQL file into your MariaDB database:

```bash
mariadb -u <username> -p 'ar0613$Casting' < 'ar0613$Casting.sql'
```

### Connect to the Database

The application connects through an SSH tunnel forwarding local port `5000` to the database server's port `3306`.

### Compile and Run

```bash
javac -cp mariadb-java-client.jar AcademicCastingApp.java

java -cp ".:mariadb-java-client.jar" AcademicCastingApp \
  -dbname "ar0613$Casting" \
  -user "<username>" \
  -password "<password>"
```

## Acknowledgments

Developed as part of CMPT 307 at Westminster University.

