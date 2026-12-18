<!--
    Darts Scorer — Project documentation
    Maintained alongside application development.
-->

# 🎯 Darts Scorer

A native Android darts scoring application built with Kotlin and
Jetpack Compose, designed for casual matches, competitive play
and long-term player performance tracking.

The application follows an offline-first architecture, with optional
Google Drive integration for backup and restoration.

## Project Status

🚧 Currently in development — Initial project setup.

## Planned Features

### Game Modes

- X01 (301, 501, 701 and custom scores)
- Configurable entry and checkout rules
- Standard and Cut-Throat Cricket
- Around the Clock

### Match Management

- Support for up to 8 players
- Persistent player profiles
- Configurable legs and sets
- Automatic starting player rotation
- Match recovery and resumption
- Undo and redo functionality

### Scoring

- Individual dart input
- Three-dart visit input
- Automatic bust detection
- Intelligent checkout suggestions
- Live scoring averages
- Animated scoring announcements
- Optional text-to-speech announcer

### Statistics

- Match, leg and lifetime statistics
- Three-dart and first-nine averages
- Checkout and double accuracy
- Scoring distribution
- Segment heatmaps
- Historical performance charts
- Head-to-head records
- Player leaderboards

### Data Management

- Offline local database
- JSON backup and restoration
- CSV statistics export
- Selective player export
- Optional Google Drive integration
- Automatic background backups
- Conflict-aware data restoration

## Technology Stack

| Technology | Purpose |
|------------|---------|
| Kotlin | Programming language |
| Jetpack Compose | Declarative user interface |
| Material 3 | Design system |
| MVVM | Presentation architecture |
| Room | Local database |
| Hilt | Dependency injection |
| Navigation Compose | Screen navigation |
| Coroutines | Asynchronous operations |
| StateFlow | Reactive UI state management |
| WorkManager | Background tasks |
| Google Drive API | Cloud backup and restoration |
| JUnit | Unit testing |
| GitHub Actions | Continuous integration |

## Architecture

The application will follow a layered architecture with clear
separation of responsibilities.

### Domain Layer

- Game engines and scoring rules
- Checkout calculations
- Statistics calculations
- Domain models
- Business logic and use cases

The domain layer will remain independent of Android frameworks,
allowing business logic to be tested directly with JVM unit tests.

### Data Layer

- Room database and data access objects
- Repository implementations
- Data serialization
- Import and export operations
- Google Drive integration

### Presentation Layer

- Jetpack Compose screens
- ViewModels
- UI state management
- Navigation
- User interactions

## Technical Requirements

- Minimum Android version: Android 8.0 (API 26)
- Native Android development
- Full offline functionality
- Optional internet connectivity for cloud backups

## Development Roadmap

- [ ] Project initialization
- [ ] Core domain models
- [ ] X01 scoring engine
- [ ] Checkout calculator
- [ ] Database implementation
- [ ] Player profiles
- [ ] Match configuration
- [ ] Live scoring interface
- [ ] Additional game modes
- [ ] Statistics engine
- [ ] Statistics dashboard
- [ ] Local import and export
- [ ] Google Drive integration
- [ ] Automatic backups
- [ ] Settings and accessibility
- [ ] Continuous integration and release

## Testing Strategy

- Unit tests for scoring rules and game engines
- Unit tests for statistical calculations
- Database and migration tests
- ViewModel tests
- Compose UI tests
- Backup and restoration tests

## Author

**Andreas Evangeliou**

[GitHub](https://github.com/Evang2)