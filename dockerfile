# FGD verification image. Build: docker build -f dockerfile -t fgd:v1.0 .
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY fgd-verification-v2/src/main/java ./java
RUN javac -d classes $(find java -name '*.java') \
 && jar --create --file fgd.jar --main-class com.fgd.FalseGreenDetector -C classes .

FROM eclipse-temurin:21-jre
COPY --from=build /src/fgd.jar /opt/fgd/fgd.jar
WORKDIR /evidence
ENTRYPOINT ["java", "-jar", "/opt/fgd/fgd.jar"]
