# BookedMR — Project Context

## 1. Overview

BookedMR is an internal Meeting Room Booking System
designed to simplify meeting room discovery, availability
checking, booking, and daily booking quota management.

The project is a personal internship initiative.
Company approval for production use is pending.

## 2. Objectives

- Provide a user-friendly room availability timetable.
- Simplify meeting room reservations.
- Prevent room and user booking conflicts.
- Enforce daily booking quotas.
- Provide administrative management.
- Maintain booking history and audit logs.
- Support desktop, tablet, and mobile devices.

## Hybrid delivery roadmap

Work through M01–M08 one module at a time. Verify the Spring Boot backend
and publish the API contract first. The user then implements the Angular
frontend for that module before work moves on to the next module.
See the [M01 authentication contract](M01_AUTH_API.md).

## 3. Technology Stack

### Frontend
- Angular
- TypeScript
- Responsive Web Application
- REST API integration

### Backend
- Java 21
- Spring Boot 4
- Spring Security
- Spring Data JPA
- Bean Validation
- OAuth2 Resource Server / JWT
- Maven Wrapper
- JUnit 5

### Database
- PostgreSQL 16
- Flyway
- Hibernate schema validation

## 4. Architecture

- Modular monolith.
- Angular frontend and Spring Boot REST backend.
- PostgreSQL as the authoritative database.
- Controller, Service, Repository, Entity, DTO separation.
- Backend-enforced validation and authorization.
- Explicit transaction boundaries.
- Store timestamps as UTC instants.
- Business timezone: Asia/Bangkok.

## 5. Repository Structure

- frontend/: Angular application.
- backend/: Spring Boot application.
- docs/: Project documentation.
- AGENTS.md: Coding agent instructions.

Backend base package:
com.bookedmr.backend

## 6. User Roles

EMPLOYEE:
- View room availability.
- Search and filter meeting rooms.
- Create, modify, and cancel own bookings.
- View own booking history and quota.

ADMIN:
- Inherits employee permissions and booking restrictions.
- Manage users, buildings, floors, rooms, and equipment.
- Manage operating hours and maintenance periods.
- Configure booking quota policies.
- Manage bookings and inspect audit records.

## 7. Version 1 Modules

| ID | Module |
|----|--------|
| M01 | Authentication |
| M02 | User & Role Management |
| M03 | Building Management |
| M04 | Meeting Room Management |
| M05 | Room Availability |
| M06 | Room Booking |
| M07 | Booking Quota Management |
| M08 | Booking Management |

Deferred:
- M09: General Notifications.
- M10: Dashboard & Reporting.
- Microsoft 365 / Outlook integration.

Account invitation and password reset emails remain
part of M01 Authentication.

## 8. Integration Strategy

Standalone First, Integration Ready.

V1 manages bookings using its own database.

Future Microsoft 365 integration requires company approval
and a strategy to prevent cross-system double bookings.

Do not operate both systems as independent production
booking sources for the same rooms.

## 9. Database Baseline

Development database: bookedmr_db

Shared Flyway baseline: V1 through V7.

Development stays at V7. The isolated `bookedmr_test_db` also has private
V8, which must remain available to its guarded Flyway runner. The next
shared migration is V9. See [D24](BUSINESS_RULES.md#first-admin-seeding).

Business tables: 18.

Existing applied migrations must not be modified.

Database credentials are supplied through local
environment configuration and must not be committed.

## 10. Documentation

- AGENTS.md: Mandatory development instructions.
- BUSINESS_RULES.md: Confirmed project requirements.
- DEVELOPMENT_STATUS.md: Current implementation status.

Read only documentation sections relevant to the task.

Unconfirmed requirements must not be treated as approved.
