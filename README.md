# Academic Casting Database Manager

<div align="center">

**A Java and MariaDB application for managing theatrical productions, actors, character requirements, and casting decisions.**

[![Java](https://img.shields.io/badge/Java-ED8B00?style=flat-square&logo=openjdk&logoColor=white)](https://www.oracle.com/java/)
[![MariaDB](https://img.shields.io/badge/MariaDB-003545?style=flat-square&logo=mariadb&logoColor=white)](https://mariadb.org/)
[![SQL](https://img.shields.io/badge/SQL-4479A1?style=flat-square&logo=mysql&logoColor=white)](https://www.mysql.com/)

</div>

## Overview

The Academic Casting Database Manager (ACD) is a command-line application developed for CMPT 307. It provides a centralized database for organizing theatrical productions, maintaining actor profiles, tracking performance experience, and evaluating potential casting matches.

The application uses Java, JDBC, and MariaDB to query and update a relational database. Its casting matcher evaluates actors against character requirements using both strict and flexible matching criteria.

## Database Design

The database was designed using an Entity Relationship Diagram (ERD) and a relational schema to organize productions, actors, characters, and theatrical skills.

### Entity Relationship Diagram

<img width="969" height="700" alt="Screenshot 2026-12-13 at 7 10 51 PM" src="https://github.com/user-attachments/assets/9c9c0863-e8ad-49e4-8ef4-ae0f7ce9a686" />


### Relational Schema

<img width="876" height="489" alt="Screenshot 2026-12-13 at 7 10 32 PM" src="https://github.com/user-attachments/assets/0fcef989-171d-4b51-84c9-638caaddb671" />


## Database Structure

The database consists of seven tables:

| Table | Description |
|---|---|
| `Title` | Stores production information, including title, playwright, composer, runtime, and cast size. |
| `Character` | Stores character descriptions, casting requirements, and production associations. |
| `Actor` | Stores actor profiles, including age range, vocal range, race, and gender. |
| `SkillCatalog` | Maintains the catalog of theatrical skills. |
| `CharacterSkill` | Connects characters to their required skills. |
| `ActorSkill` | Tracks actors' skills and whether they have completed them. |
| `Resume` | Connects actors to characters they have previously performed. |

The `CharacterSkill`, `ActorSkill`, and `Resume` tables implement many-to-many relationships.

## Features

- **Production Management:** Browse productions and their associated character breakdowns.
- **Character Management:** View character descriptions, casting requirements, and required skills.
- **Actor Management:** Browse actor profiles, skills, and performance resumes.
- **Casting Matcher:** Evaluate potential actors for a character using strict or flexible matching.
- **Actor Registration:** Add new actors to the database.
- **Production Registration:** Add new productions and their associated information.
- **Character Registration:** Create characters and assign required skills.
- **Skill Tracking:** Update an actor's skill completion status.
- **Resume Management:** Record an actor's previous performance credits.

## Casting Matcher

The application provides two approaches to evaluating potential casting matches.

| Criteria | Strict Matching | Flexible Matching |
|---|---|---|
| Vocal range | Required match | Required match |
| Age range | Overlapping range | Overlapping range |
| Gender | Required match when specified | Not filtered |
| Race | Required match when specified | Not filtered |
| Required skills | All must be completed | Ranked by completed skills |

Strict matching returns actors who satisfy all specified character requirements, including every required skill.

Flexible matching prioritizes vocal range and age compatibility, then ranks actors according to the proportion of required skills they have completed.

## Technologies

- **Java** – Application logic and command-line interface.
- **MariaDB** – Relational database management.
- **JDBC** – Java database connectivity.
- **SQL** – Database queries and data manipulation.
- **Prepared Statements** – Parameterized database operations.
- **SSH Tunneling** – Secure connection to the university database server.

## Getting Started

### Requirements

- Java JDK 17 or later
- MariaDB JDBC driver
- Access to the Westminster CMPT 307 database service
- CMPT 307 SSH access credentials and private key

### 1. Obtain Database Access

Database access is provided through Westminster University's CMPT 307 database service.

Visit the [CMPT 307 Database Portal](https://cs.westminsteru.edu/cmpt307/) and follow the course instructions to generate your database access token.

You will need the database credentials provided by the portal to connect to the application.

**Keep your token and SSH private key private. Never commit credentials to your repository.**

### 2. Open the SSH Tunnel

The application connects to the university's MariaDB server through an SSH tunnel.

Open a terminal and establish the tunnel:

```bash
ssh -i id_ecdsa.cmpt307 -L 5000:localhost:3306 -p 2322 student@cs.westminsteru.edu
```

This forwards your local port `5000` to the MariaDB server's port `3306`.

Keep the SSH connection open while using the application.

### 3. Configure the JDBC Driver

Download the MariaDB JDBC driver and place the `.jar` file in your project directory.

### 4. Compile and Run

Compile the application:

```bash
javac -cp mariadb-java-client.jar AcademicCastingApp.java
```

Run the application with your database credentials:

```bash
java -cp ".:mariadb-java-client.jar" AcademicCastingApp \
  -dbname "ar0613$Casting" \
  -user "<token-username>" \
  -password "<token-password>"
```

Replace the placeholders with the credentials generated through the CMPT 307 portal.

## Project Structure

```text
AcademicCastingDatabase/
├── AcademicCastingApp.java
├── ar0613$Casting.sql
├── docs/
│   ├── erd.png
│   └── relational-schema.png
└── mariadb-java-client.jar
```

The SQL file contains the database schema and sample data used during development. The hand-drawn diagrams document the database design.


### Contributors

<a href="https://github.com/Scottd28/ChatRoom/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=Scottd28/ChatRoom" alt="Contributors" />
</a>

<p align="right">(<a href="#readme-top">back to top</a>)</p>

## Acknowledgments

Developed as part of **CMPT 307 – Database Systems** at Westminster University.
