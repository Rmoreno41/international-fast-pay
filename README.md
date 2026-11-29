# International Fast Pay

![CI](https://github.com/TU_USUARIO_GITHUB/international-fast-pay/actions/workflows/ci.yml/badge.svg)

API mínima en Quarkus (Java 21) que expone un endpoint de estado. Es la base del proyecto del curso Fundamentos de DevOps: sobre ella se construyen los pipelines de CI y CD.

## Flujo CI/CD

```mermaid
flowchart LR
    A[Push o PR en GitHub] --> B[CI: GitHub Actions]
    B --> B1[Checkout] --> B2[Java 21 y dependencias] --> B3[Compilar y probar] --> B4[Gitleaks]
    B4 --> C[CD: Jenkins]
    C --> C1[Clonar] --> C2[Construir imagen Docker] --> C3[Publicar en Docker Hub] --> C4[Desplegar]
```

- **CI (`.github/workflows/ci.yml`):** se ejecuta en cada push y pull request. Descarga el código, instala Java 21 y las dependencias, compila, ejecuta las pruebas y revisa que no haya secretos en el código.
- **CD (`Jenkinsfile`):** clona el repositorio, construye la imagen Docker, la publica en Docker Hub con el número de build como versión y la deja lista para desplegar.

## Estructura

| Ruta | Contenido |
|---|---|
| `src/` | Código de la aplicación y pruebas |
| `.github/workflows/ci.yml` | Pipeline de CI |
| `Jenkinsfile` | Pipeline de CD |
| `Dockerfile` | Construcción de la imagen |
| `jenkins/` | Jenkins local con Docker |
| `docs/` | Documentación técnica y capturas |

## Ejecutar en local

```bash
mvn quarkus:dev          # http://localhost:8080/estado
mvn verify               # pruebas
docker build -t international-fast-pay .
docker run -p 8080:8080 international-fast-pay
```

## Enlaces

- Imagen publicada: https://hub.docker.com/r/TU_USUARIO_DOCKERHUB/international-fast-pay
- Documentación técnica: [docs/](docs/)
