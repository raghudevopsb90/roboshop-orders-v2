FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn clean package -DskipTests -B

FROM eclipse-temurin:17-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates wget \
    && wget -O /tmp/global-bundle.pem https://truststore.pki.rds.amazonaws.com/global/global-bundle.pem \
    && awk 'BEGIN {n=0} /BEGIN CERTIFICATE/ {n++; file=sprintf("/tmp/rds-%03d.pem", n)} {print > file}' /tmp/global-bundle.pem \
    && for cert in /tmp/rds-*.pem; do \
         keytool -importcert -noprompt -alias "rds-$(basename "$cert" .pem)" -file "$cert" \
           -keystore "$JAVA_HOME/lib/security/cacerts" -storepass changeit; \
       done \
    && rm -rf /tmp/global-bundle.pem /tmp/rds-*.pem /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/orders.jar .
EXPOSE 8007
CMD ["java", "-jar", "orders.jar"]
