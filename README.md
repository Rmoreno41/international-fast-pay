# International Fast Pay

![CI](https://github.com/Rmoreno41/international-fast-pay/actions/workflows/ci.yml/badge.svg)

International Fast Pay es una solución de pagos internacionales que orquesta los pagos hacia diferentes rieles para reducir los tiempos de entrega. Este repositorio contiene una API mínima en Quarkus (Java 21), los pipelines de integración continua (CI) y entrega continua (CD), los manifiestos de despliegue en Kubernetes y la configuración de seguridad y monitoreo.

## Flujo completo

```mermaid
flowchart LR
    A[Rama de trabajo] --> B[Pull request hacia main]
    B --> C[CI: GitHub Actions]
    C -->|Gitleaks, pruebas, SonarCloud, Snyk en verde| D[Merge a main]
    C -->|en rojo| A
    D --> E[CD: Jenkins]
    E --> F[Imagen versionada en Docker Hub]
    F --> G[Despliegue en Kubernetes]
    G --> H[Prometheus recolecta métricas]
    H --> I[Grafana: dashboard y alerta]
```

Ningún cambio llega a `main` sin pull request y sin el CI en verde. La rama `main` está protegida con un ruleset que exige ambas cosas.

## CI con GitHub Actions

Archivo: [`.github/workflows/ci.yml`](.github/workflows/ci.yml). Se ejecuta en cada push a `main` y en cada pull request hacia `main`.

| Paso | Qué hace | Por qué |
|---|---|---|
| Descarga del repositorio | Descarga el código con todo el historial (`fetch-depth: 0`) | Gitleaks revisa commits anteriores y SonarCloud distingue el código nuevo del existente |
| Detectar secretos | Gitleaks busca contraseñas, tokens y llaves | Va al inicio para fallar rápido. La action está fijada por SHA y no por etiqueta |
| Instalar Java | Java 21 (Temurin) con caché de Maven | La caché reduce el tiempo de las siguientes ejecuciones |
| Instalar dependencias | `mvn -B dependency:go-offline` | Deja la descarga de dependencias como un paso visible |
| Compilar y ejecutar pruebas | `mvn -B verify` | Compila, prueba y genera el reporte de cobertura con JaCoCo |
| Análisis de calidad con SonarCloud | Análisis estático (SAST) con Quality Gate | `sonar.qualitygate.wait=true` hace que el pipeline falle si el Quality Gate no pasa |
| Análisis de dependencias con Snyk | Busca vulnerabilidades conocidas en las librerías (SCA) | Falla con vulnerabilidades altas o críticas (`--severity-threshold=high`) |

Secretos usados en GitHub: `SONAR_TOKEN` y `SNYK_TOKEN`.

## CD con Jenkins

Archivo: [`Jenkinsfile`](Jenkinsfile). Jenkins revisa el repositorio cada 5 minutos (`pollSCM`) y ejecuta el pipeline cuando hay cambios en `main`.

| Stage | Qué hace |
|---|---|
| Clonar repositorio | `checkout scm` |
| Construir imagen Docker | `docker build` con el número de build como versión y `latest` |
| Publicar imagen | Publica en Docker Hub con la credencial `dockerhub` |
| Desplegar en Kubernetes | Aplica `k8s/deployment.yaml` con la imagen del build y `k8s/service.yaml`, y anota el `change-cause` con el número de build |
| Verificar despliegue | `kubectl rollout status` con un máximo de 180 s; si los pods nuevos no quedan listos, el pipeline falla |

Credenciales en Jenkins: `dockerhub` (usuario y token de Docker Hub) y `kubeconfig-ifp` (archivo kubeconfig de la ServiceAccount `jenkins-deployer`).

La imagen de Jenkins está definida en [`jenkins/Dockerfile`](jenkins/Dockerfile): Jenkins LTS con el cliente de Docker y `kubectl` en versión fija.

## Kubernetes

| Archivo | Contenido |
|---|---|
| [`k8s/deployment.yaml`](k8s/deployment.yaml) | 2 réplicas, límites de CPU y memoria, readinessProbe y livenessProbe sobre `/estado` |
| [`k8s/service.yaml`](k8s/service.yaml) | Service NodePort en el puerto 30080, con el puerto nombrado `http` |
| [`k8s/rbac/jenkins-deployer.yaml`](k8s/rbac/jenkins-deployer.yaml) | ServiceAccount de Jenkins con permisos mínimos: solo puede actualizar el Deployment y el Service de International Fast Pay |

El archivo de RBAC lo aplica un administrador una sola vez. Jenkins no lo aplica, para que no pueda modificar sus propios permisos.

## Monitoreo

| Archivo | Contenido |
|---|---|
| [`k8s/monitoring/values.yaml`](k8s/monitoring/values.yaml) | Configuración de kube-prometheus-stack (chart 94.5.0) para Docker Desktop |
| [`k8s/monitoring/servicemonitor-ifp.yaml`](k8s/monitoring/servicemonitor-ifp.yaml) | Le indica a Prometheus que recolecte `/q/metrics` de la app cada 15 s |
| [`k8s/monitoring/dashboard-international-fast-pay.json`](k8s/monitoring/dashboard-international-fast-pay.json) | Dashboard de Grafana: pods listos, reinicios, latencia, CPU, memoria y peticiones por segundo |

La app expone sus métricas con Micrometer (`quarkus-micrometer-registry-prometheus`). En Grafana hay una alerta, "International Fast Pay - pods no disponibles", que se dispara si hay menos de 2 pods listos durante 30 s.

## Direcciones en el entorno local

| Componente | Dirección |
|---|---|
| International Fast Pay | http://localhost:30080/estado |
| Métricas de la app | http://localhost:30080/q/metrics |
| Grafana | http://localhost:30300 (dashboard: `/d/international-fast-pay`) |
| Prometheus | http://localhost:30090 |
| Jenkins | http://localhost:8081 |

## Montar el entorno

Requisitos: Docker Desktop con Kubernetes activado, `kubectl` y Helm.

```powershell
# Permisos de Jenkins en el clúster (una sola vez, como administrador)
kubectl apply -f k8s/rbac/jenkins-deployer.yaml

# Jenkins con Docker y kubectl
docker build -t jenkins-k8s:1.0 ./jenkins
docker run -d --name jenkins -p 8081:8080 -v jenkins_home:/var/jenkins_home -v /var/run/docker.sock:/var/run/docker.sock jenkins-k8s:1.0

# Prometheus y Grafana
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts
helm install monitoring prometheus-community/kube-prometheus-stack --version 94.5.0 --namespace monitoring --create-namespace -f k8s/monitoring/values.yaml
kubectl apply -f k8s/monitoring/servicemonitor-ifp.yaml
```

El dashboard se importa en Grafana desde *Dashboards → New → Import* con el archivo JSON.

## Ejecutar la app en local

El repositorio incluye Maven Wrapper, así que no hace falta tener Maven instalado:

```powershell
.\mvnw.cmd quarkus:dev
```

Luego abrir http://localhost:8080/estado. La respuesta es `International Fast Pay activo`.

## Estructura del repositorio

| Ruta | Contenido |
|---|---|
| `src/` | Código de la aplicación y pruebas |
| `pom.xml`, `mvnw`, `.mvn/` | Dependencias, Maven Wrapper y versión fija de Maven |
| `.github/workflows/ci.yml` | Pipeline de CI |
| `Jenkinsfile`, `jenkins/` | Pipeline de CD e imagen de Jenkins |
| `Dockerfile` | Imagen de la aplicación |
| `k8s/` | Manifiestos de Kubernetes, RBAC y monitoreo |
| `docs/` | Documentación técnica, informe de seguridad y capturas |

## Enlaces

- Imagen en Docker Hub: https://hub.docker.com/r/rmoreno41/international-fast-pay
- Análisis en SonarCloud: https://sonarcloud.io/project/overview?id=Rmoreno41_international-fast-pay
- Ejecuciones del CI: [pestaña Actions](https://github.com/Rmoreno41/international-fast-pay/actions)
- Documentación técnica: [docs/](docs/)
