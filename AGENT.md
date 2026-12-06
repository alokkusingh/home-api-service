# Agent Guide

## Scope
- This is the Home Stack Spring Boot REST API for household/financial data, using JPA, security, MQTT integration, and shared `home-commons` modules.
- The project targets Java 21 and uses Maven; consult `pom.xml` for the effective compiler and test settings.

## Development
- Build with `./mvnw clean package` and run relevant tests with `./mvnw test`.
- API and protobuf contracts are used by other Home Stack components. When changing a `.proto` file, follow the generation commands in `README.md` and keep generated sources and consumers compatible.
- Keep database and MQTT credentials in external runtime configuration; never add them to source, tests, or examples.
- Financial and personal data must not be copied into fixtures, logs, or test output. Do not connect to a real database or broker for tests without explicit authorization.