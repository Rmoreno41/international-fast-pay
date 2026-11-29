# International Fast Pay

![CI](https://github.com/Rmoreno41/international-fast-pay/actions/workflows/ci.yml/badge.svg)

International Fast Pay es una solución de pagos internacionales que orquesta los pagos hacia diferentes rieles para reducir los tiempos de entrega. Este repositorio contiene una API mínima en Quarkus (Java 21) y los pipelines de integración continua (CI) y entrega continua (CD).

## Flujo CI/CD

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

Ningún cambio llega a `main` sin pasar por un pull request y sin que el CI quede en verde. La rama `main` está protegida con un ruleset que exige ambas cosas.

## Decisión de herramientas

En una etapa anterior del proyecto se diseñó la arquitectura de CI/CD sobre Azure DevOps, por ser la plataforma que usa el caso real que inspira International Fast Pay. Para este laboratorio se optó por GitHub Actions (CI) y Jenkins (CD) por dos razones:

- **Costo:** Azure DevOps exige solicitar el beneficio gratuito de ejecución de pipelines para organizaciones nuevas, y el despliegue en Azure consume créditos de una suscripción. GitHub Actions es gratuito sin límite de minutos en repositorios públicos, y Jenkins es open source y corre en local con Docker.
- **Facilidad de aprendizaje:** GitHub Actions se configura con un archivo YAML dentro del mismo repositorio, tiene una curva de aprendizaje baja y una comunidad amplia de acciones reutilizables. Jenkins, aunque tiene una curva más alta, es una de las herramientas de CD más usadas en la industria.

Los principios se mantienen frente al diseño original: pipelines como código, validación de seguridad en el CI, protección de la rama principal e imágenes versionadas.

## CI con GitHub Actions

Archivo: [`.github/workflows/ci.yml`](.github/workflows/ci.yml)

Se ejecuta automáticamente en cada push a `main` y en cada pull request hacia `main`.

| Paso | Qué hace | Por qué |
|---|---|---|
| Descarga del repositorio | Descarga el código con todo el historial (`fetch-depth: 0`) | Gitleaks necesita revisar commits anteriores, no solo el código actual |
| Detectar secretos | Revisa con Gitleaks que no haya contraseñas, tokens ni llaves en el código | Va justo después del checkout para fallar rápido: si hay un secreto, el pipeline se detiene en segundos |
| Instalar Java | Instala Java 21 (Temurin) y guarda en caché las dependencias de Maven | La caché reduce el tiempo de las siguientes ejecuciones |
| Instalar dependencias | `mvn -B dependency:go-offline` | Deja la descarga de dependencias como una etapa visible y separada |
| Compilar y ejecutar pruebas | `mvn -B verify` | Compila, ejecuta las pruebas y empaqueta; si una prueba falla, el pipeline falla |

Los comandos de Maven usan `-B` (modo batch) para que el pipeline no se quede esperando interacción y los logs sean legibles.

## CD con Jenkins

Archivo: [`Jenkinsfile`](Jenkinsfile)

| Stage | Qué hace | Por qué |
|---|---|---|
| Clonar repositorio | `checkout scm` | Descarga el mismo repositorio y rama desde donde Jenkins leyó el Jenkinsfile |
| Construir imagen Docker | `docker build` con dos etiquetas: el número de build y `latest` | El número de build da versionamiento y permite volver a una versión anterior |
| Publicar imagen | Inicia sesión en Docker Hub y publica la imagen | Las credenciales se guardan en Jenkins (id `dockerhub`), nunca en el código |
| Desplegar | Informa la imagen lista para desplegar | El despliegue es agnóstico; en la siguiente fase se hace en Kubernetes |

Al terminar, el bloque `post` cierra la sesión de Docker Hub siempre, aunque algún stage falle.

### Requisitos para ejecutarlo en Jenkins

- Docker disponible en el agente de Jenkins.
- Una credencial de tipo *Username with password* con id `dockerhub`, con el usuario y un token de acceso de Docker Hub.

## Imagen Docker

Archivo: [`Dockerfile`](Dockerfile)

El Dockerfile usa dos etapas (*multi-stage build*):

1. **build:** parte de una imagen con Maven y el JDK completo, descarga las dependencias y compila la aplicación. Las pruebas no se repiten porque ya corrieron en el CI.
2. **final:** parte de una imagen que solo trae Java (JRE) y copia únicamente la aplicación compilada. Corre con un usuario sin privilegios (`USER 1001`).

Así la imagen final es más pequeña y no lleva Maven, el compilador ni el código fuente.

## Estructura del repositorio

| Ruta | Contenido |
|---|---|
| `src/main/java` | Código de la aplicación (endpoint `GET /estado`) |
| `src/test/java` | Prueba del endpoint |
| `pom.xml` | Dependencias y configuración de Maven |
| `.github/workflows/ci.yml` | Pipeline de CI |
| `Jenkinsfile` | Pipeline de CD |
| `Dockerfile` | Construcción de la imagen |
| `docs/` | Documentación técnica y capturas de evidencia |

## Ejecutar en local

Requisitos: Docker.

```bash
docker build -t international-fast-pay:local .
docker run --rm -p 8080:8080 international-fast-pay:local
```

Luego abrir http://localhost:8080/estado. La respuesta es `International Fast Pay activo`.

## Enlaces

- Imagen en Docker Hub: https://hub.docker.com/r/rmoreno41/international-fast-pay
- Documentación técnica: [docs/](docs/)
- Ejecuciones del CI: [pestaña Actions](https://github.com/Rmoreno41/international-fast-pay/actions)
