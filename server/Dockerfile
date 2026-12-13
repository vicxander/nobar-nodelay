# Runtime image for the room server. Build the distribution first (the Gradle build needs the
# Android SDK because :shared also targets Android, so we don't build inside Docker):
#   ./gradlew :server:installDist
#   docker build -t nobar-room-server server
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY build/install/server /app
ENV PORT=8080
EXPOSE 8080
# Run as an unprivileged user.
RUN useradd --system --no-create-home nobar
USER nobar
CMD ["/app/bin/server"]
