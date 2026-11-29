# Documentación técnica: CI/CD de International Fast Pay

Laboratorio técnico, Actividad 3 – Fundamentos de DevOps.
Repositorio: https://github.com/Rmoreno41/international-fast-pay

## 1. Introducción

International Fast Pay es una solución de pagos internacionales que orquesta los pagos hacia diferentes rieles para reducir los tiempos de entrega. Para este laboratorio se construyó una API mínima en Quarkus (Java 21) con un endpoint `GET /estado`, y sobre ella dos pipelines:

- **CI con GitHub Actions:** compila, prueba y valida el código en cada push y pull request.
- **CD con Jenkins:** clona el repositorio, construye la imagen Docker, la publica en Docker Hub y la deja lista para desplegar en cualquier entorno.


## 2. Flujo CI/CD

```mermaid
flowchart LR
    A[Rama de trabajo] --> B[Pull request hacia main]
    B --> C[CI: GitHub Actions]
    C -->|en verde| D[Merge a main]
    C -->|en rojo| A
    D --> E[CD: Jenkins]
    E --> F[Imagen versionada en Docker Hub]
    F --> G[Despliegue: Kubernetes en la siguiente fase]
```

Ningún cambio llega a `main` sin pasar por un pull request y sin que el CI quede en verde. Si el CI falla, el desarrollador lo ve en su propio PR, corrige en su rama y vuelve a intentar.

## 3. Herramientas seleccionadas y justificación

| Herramienta | Uso en el proyecto | Por qué se eligió |
|---|---|---|
| **Git y GitHub** | Control de versiones, pull requests y protección de rama | Plataforma estándar de la industria; el código, la revisión y el CI viven en el mismo lugar |
| **GitHub Actions** | Pipeline de CI | Se configura con un YAML dentro del repositorio (pipeline como código), es gratuito en repositorios públicos y tiene una comunidad amplia de acciones reutilizables |
| **Maven** | Dependencias, compilación y pruebas | Herramienta estándar de Java; `mvn verify` compila, prueba y empaqueta en un solo comando |
| **Gitleaks** | Detección de secretos en el CI | Open source (MIT); detecta contraseñas, tokens y llaves antes de que lleguen a `main`, revisando todo el historial |
| **Jenkins** | Pipeline de CD | Open source y muy usado en la industria; el Jenkinsfile queda versionado en el repositorio y maneja credenciales sin exponerlas |
| **Docker** | Construcción de la imagen | La aplicación se ejecuta igual en cualquier entorno; la imagen es la unidad que se despliega |
| **Docker Hub** | Registro de imágenes | Gratuito para imágenes públicas; desde ahí cualquier servidor o clúster puede descargar la imagen |

### Decisión frente a Azure DevOps

En una etapa anterior del proyecto (Actividad 2) diseñé la arquitectura de CI/CD sobre Azure DevOps, porque es la plataforma del caso real que inspira International Fast Pay. Para este laboratorio opté por GitHub Actions y Jenkins por dos razones:

- **Costo:** en organizaciones nuevas de Azure DevOps hay que solicitar el beneficio gratuito de ejecución de pipelines, y desplegar en Azure consume créditos de una suscripción. GitHub Actions es gratuito sin límite de minutos en repositorios públicos, y Jenkins corre en local con Docker sin costo.
- **Facilidad de aprendizaje:** GitHub Actions tiene una curva de aprendizaje baja y mucha documentación. Jenkins tiene una curva más alta, pero aprenderlo es valioso porque sigue siendo una de las herramientas de CD más usadas.

Los principios del diseño original se mantienen: pipelines como código, seguridad dentro del CI, protección de la rama principal e imágenes versionadas.

### Relación con los principios DevOps

Siguiendo las tres vías de Kim et al. (2022):

- **Primera vía (flujo):** el CI y el CD automatizan el camino del código desde el commit hasta una imagen publicada, sin pasos manuales.
- **Segunda vía (retroalimentación):** el CI avisa en minutos, dentro del mismo PR, si una prueba falla o si hay un secreto en el código. Gitleaks va al inicio del pipeline para fallar rápido.
- **Tercera vía (aprendizaje):** cada ejecución queda registrada en GitHub Actions, con su log y el reporte de Gitleaks, lo que permite revisar qué pasó en cualquier cambio.

## 4. Pipeline de CI con GitHub Actions

Archivo: `.github/workflows/ci.yml`

```yaml
name: Continuous Integration International Fast Pay
on:
  push:
    branches:
      - main
  pull_request:
    branches:
      - main
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - name: Descarga del Repositorio
        uses: actions/checkout@v7
        with:
          fetch-depth: 0
      - name: Detectar Secretos
        uses: gitleaks/gitleaks-action@v3
        env:
          GITHUB_TOKEN: ${{secrets.GITHUB_TOKEN}}
      - name: Instalar Java
        uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: '21'
          cache: maven
      - name: Instalar dependencias
        run: mvn -B dependency:go-offline
      - name: Compilar y ejecutar pruebas
        run: mvn -B verify
```

| Paso | Qué hace | Por qué |
|---|---|---|
| `on` | Ejecuta el pipeline en cada push a `main` y en cada PR hacia `main` | Protege la rama principal: todo lo que llega ahí queda validado |
| Descarga del repositorio | Descarga el código con todo el historial (`fetch-depth: 0`) | Gitleaks necesita el historial, porque un secreto borrado sigue en commits anteriores |
| Detectar secretos | Gitleaks revisa el código y el historial | Va justo después del checkout para fallar rápido (*fail fast*): si hay un secreto, no se gasta tiempo compilando |
| Instalar Java | Java 21 (Temurin) con caché de Maven | La caché evita descargar las dependencias en cada ejecución |
| Instalar dependencias | `mvn -B dependency:go-offline` | Deja la descarga como una etapa visible: si falla, se sabe que fue un problema de dependencias |
| Compilar y ejecutar pruebas | `mvn -B verify` | Compila, ejecuta las pruebas y empaqueta; si una prueba falla, el pipeline falla |

Los comandos usan `-B` (modo batch) para que Maven no espere interacción y los logs sean legibles.

### Evidencias del CI

Primera ejecución en verde, disparada automáticamente por un push:

![CI en verde](capturas/01-ci-primera-ejecucion-verde.png)

![Resumen de la ejecución](capturas/02-ci-resumen-ejecucion.png)

Pasos del job con su duración:

![Pasos del job](capturas/02b-ci-pasos-del-job.png)

Log de las pruebas: `Tests run: 1, Failures: 0, Errors: 0` y `BUILD SUCCESS`. Quarkus levanta la aplicación real para la prueba y le hace una petición HTTP al endpoint:

![Pruebas y build](capturas/03-ci-pruebas-build-success.png)

Gitleaks sin hallazgos, con su reporte SARIF guardado como artefacto de la ejecución:

![Gitleaks sin secretos](capturas/04-ci-gitleaks-sin-secretos.png)

## 5. Prueba de seguridad: un secreto bloqueado

Para comprobar que la validación funciona, en una rama aparte se subió un archivo con un token falso con formato de token de GitHub y se abrió un PR hacia `main`. El pipeline falló en **7 segundos**, porque Gitleaks está al inicio y los demás pasos no llegaron a ejecutarse:

![PR con el token falso bloqueado](capturas/05-pr-token-falso-bloqueado.png)

Gitleaks muestra la regla que se activó (`github-pat`), el archivo, la línea y el commit:

![Detalle del hallazgo](capturas/05b-gitleaks-detalle-hallazgo.png)

El PR se cerró sin hacer merge. Con un secreto real, además habría que rotarlo de inmediato, porque ya quedó expuesto en el historial.

## 6. Protección de la rama principal

Durante la prueba anterior noté que GitHub permitía hacer merge aunque el CI estuviera en rojo. Por eso configuré un ruleset sobre `main` que exige:

- Un pull request antes de integrar cualquier cambio.
- Que el check `build` del CI pase.
- Sin bypass: la regla aplica también para el dueño del repositorio.

![Ruleset de protección](capturas/06-ruleset-proteccion-main.png)

Con la regla activa, el botón de merge queda bloqueado mientras el CI corre, marcado como *Required*:

![Merge bloqueado](capturas/08-pr-merge-bloqueado-ci-en-curso.png)

Y se habilita solo cuando el CI pasa:

![Checks aprobados](capturas/09-pr-checks-aprobados.png)

![Merge completado](capturas/10-pr-merge-completado.png)

Esta ejecución tardó 26 segundos frente a los 45 de la primera, gracias a la caché de Maven.

## 7. Pipeline de CD con Jenkins

Archivo: `Jenkinsfile`

```groovy
pipeline {
    agent any

    environment {
        IMAGEN  = 'rmoreno41/international-fast-pay'
        VERSION = "${env.BUILD_NUMBER}"
    }

    stages {
        stage('Clonar repositorio') {
            steps {
                checkout scm
            }
        }

        stage('Construir imagen Docker') {
            steps {
                sh 'docker build -t $IMAGEN:$VERSION -t $IMAGEN:latest .'
            }
        }

        stage('Publicar imagen') {
            steps {
                withCredentials([usernamePassword(credentialsId: 'dockerhub',
                                                  usernameVariable: 'DH_USER',
                                                  passwordVariable: 'DH_TOKEN')]) {
                    sh 'echo "$DH_TOKEN" | docker login -u "$DH_USER" --password-stdin'
                    sh 'docker push $IMAGEN:$VERSION'
                    sh 'docker push $IMAGEN:latest'
                }
            }
        }

        stage('Desplegar') {
            steps {
                echo "Imagen lista para desplegar: ${IMAGEN}:${VERSION}"
            }
        }
    }

    post {
        always {
            sh 'docker logout || true'
        }
    }
}
```

| Stage | Qué hace | Por qué |
|---|---|---|
| `environment` | Define el nombre de la imagen y su versión (`BUILD_NUMBER`) | Se cambian en un solo lugar; cada ejecución produce una versión única |
| Clonar repositorio | `checkout scm` | Trae el mismo repositorio y rama desde donde Jenkins leyó el Jenkinsfile, sin escribir la URL en el código |
| Construir imagen Docker | `docker build` con dos etiquetas: el número de build y `latest` | El número de build da trazabilidad y permite volver a una versión anterior (rollback); `latest` apunta siempre a la más reciente |
| Publicar imagen | Inicia sesión en Docker Hub y sube las dos etiquetas | El usuario y el token se guardan como credencial en Jenkins (id `dockerhub`), nunca en el código; `--password-stdin` evita que el token aparezca en los logs |
| Desplegar | Informa la imagen lista para desplegar | La actividad pide un despliegue agnóstico: la imagen versionada sirve para cualquier entorno con contenedores; en la siguiente fase se despliega en Kubernetes |
| `post { always }` | Cierra la sesión de Docker Hub | Se ejecuta aunque algún stage falle, para no dejar credenciales abiertas en el agente |

Lo que hace este pipeline es **entrega continua** (*Continuous Delivery*): deja la imagen lista, pero no la despliega sola en producción. Si además la desplegara automáticamente, sería despliegue continuo (*Continuous Deployment*).

Requisitos para ejecutarlo: Docker disponible en el agente de Jenkins y una credencial de tipo *Username with password* con id `dockerhub`, con un token de acceso de Docker Hub (no la contraseña de la cuenta).

## 8. Imagen Docker

Archivo: `Dockerfile`

```dockerfile
# Etapa 1: compila la aplicación con Maven y el JDK completo
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -B dependency:go-offline
COPY src ./src
RUN mvn -B package -DskipTests

# Etapa 2: imagen final, solo con Java (JRE) y la aplicación compilada
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/quarkus-app/ ./
EXPOSE 8080
USER 1001
CMD ["java", "-jar", "quarkus-run.jar"]
```

Decisiones del Dockerfile:

- **Dos etapas (*multi-stage build*):** la primera etapa tiene Maven y el JDK para compilar; la segunda parte de una imagen que solo trae Java para ejecutar y copia únicamente la aplicación compilada. La imagen final es más pequeña y no lleva Maven, el compilador ni el código fuente, lo que reduce las vulnerabilidades posibles.
- **Primero el `pom.xml`, después el código:** Docker guarda en caché cada instrucción. Como el `pom.xml` cambia poco, la descarga de dependencias (la parte más lenta, unos dos minutos) se reutiliza cuando solo cambia el código.
- **`-DskipTests`:** las pruebas ya corrieron en el CI; con la protección de rama, a `main` solo llega código que las pasó.
- **`USER 1001`:** la aplicación no corre como administrador dentro del contenedor.

La compilación de la app se hace dentro del Dockerfile, así que el agente de Jenkins solo necesita Docker, sin Maven ni Java instalados.

Prueba en local: la imagen se construyó y la aplicación respondió dentro del contenedor.

```bash
docker build -t international-fast-pay:local .
docker run --rm -p 8080:8080 international-fast-pay:local
```

![Contenedor respondiendo](capturas/07-contenedor-local-estado.png)

## 9. Lecciones aprendidas

- **Las rutas son exactas.** La primera vez el pipeline no se ejecutó porque la carpeta se llamaba `.gitHub` (con mayúscula). Windows no distingue mayúsculas, pero GitHub sí, y solo busca workflows en `.github/workflows`.
- **Revisar el PR antes de integrar.** Un Jenkinsfile se integró incompleto porque la versión final no estaba guardada en el editor. La pestaña *Files changed* del PR lo habría mostrado antes del merge.
- **Fallar rápido ahorra tiempo.** Con Gitleaks al inicio, un secreto detiene el pipeline en 7 segundos en lugar de esperar la compilación.
- **La caché importa.** La caché de Maven en el CI y el orden de capas en el Dockerfile reducen notablemente los tiempos de las ejecuciones siguientes.
- **La protección de rama convierte el CI en una regla.** Sin ella, el CI solo avisa; con ella, un cambio que no pasa no puede llegar a `main`.

## 10. Próximos pasos

Según las fases del proyecto del curso:

1. Ejecutar el pipeline de Jenkins y publicar la imagen en Docker Hub.
2. Reemplazar el stage "Desplegar" por el despliegue en un clúster de Kubernetes.
3. Agregar más validaciones de seguridad, como el escaneo de la imagen con Trivy.
4. Habilitar el monitoreo de la aplicación.

