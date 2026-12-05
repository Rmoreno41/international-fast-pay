# Jenkins con las herramientas que necesita el pipeline de CD de International Fast Pay
FROM jenkins/jenkins:lts-jdk21

USER root

# Cliente de Docker, copiado desde la imagen oficial (sin instalar paquetes):
# permite construir y publicar la imagen de la app usando el Docker del host
COPY --from=docker:cli /usr/local/bin/docker /usr/local/bin/docker

# kubectl para desplegar en Kubernetes.
# Versión fija y alineada con la del clúster (v1.36.1)
ARG KUBECTL_VERSION=v1.36.1
RUN curl -fsSL -o /usr/local/bin/kubectl \
      "https://dl.k8s.io/release/${KUBECTL_VERSION}/bin/linux/amd64/kubectl" \
    && chmod +x /usr/local/bin/kubectl
